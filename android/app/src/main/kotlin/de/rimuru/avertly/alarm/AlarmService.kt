package de.rimuru.avertly.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.data.sounds.SoundPlayer
import de.rimuru.avertly.data.sounds.SoundUris
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.devtools.DevTools
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.alarm.AlarmSound
import de.rimuru.avertly.domain.push.Clock
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service that rings while an alarm has ring time left: one sound for all alarms, never
 * restarted by a new one. It follows the active alarms and stops once nothing rings. It never rings
 * at full volume at the ear: see [Listening].
 */
@AndroidEntryPoint
class AlarmService : LifecycleService() {
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var alarms: ActiveAlarms
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var clock: Clock
    @Inject lateinit var devTools: DevTools
    @Inject lateinit var soundUris: SoundUris
    @Inject lateinit var soundWork: SoundWork

    /** What plays, or null while silent. */
    private var ring: Ring? = null
    // Whether it vibrates in a loop, and as an alarm or a ringtone
    private var vibratingAlarm: Boolean? = null
    private var ringOut: Job? = null
    private var player: SoundPlayer? = null
    private var vibrator: Vibrator? = null
    private var restoreAlarmVolume: Int? = null
    private var focus: AudioFocusRequest? = null
    private var callTone: Job? = null
    private var listening: ListeningWatcher? = null
    private var watching = false
    private var ringingId: String? = null

    /** Like an incoming call: a banner becomes the full-screen alarm once the screen turns off. */
    private val screenOff =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                ringingId?.let(alarms::get)?.let(notifications::showAlarmScreen)
                // Android cancels every app's vibration when the power button turns the screen off,
                // alarms too (VibrationSettings.shouldCancelVibrationOnScreenOff); one started
                // after that is spared, so the alarm keeps vibrating in a pocket
                vibratingAlarm?.let { startVibration(it) }
            }
        }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Android requires the foreground notification right away
        val ringing = AlarmPolicy.ringing(alarms.entries.value, clock.now())
        if (!goForeground(ringing)) return START_NOT_STICKY
        if (!watching) {
            watching = true
            ContextCompat.registerReceiver(
                this,
                screenOff,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            val watcher = ListeningWatcher(this).also { listening = it }
            watcher.start(lifecycleScope)
            lifecycleScope.launch {
                alarms.load()
                combine(alarms.entries, watcher.listening, ::Pair).collectLatest { (entries, now) ->
                    // Changes the entries when a call starts or ends, which restarts this
                    controller.callChanged(now.inCall)
                    while (true) {
                        val wait = update(entries, now) ?: break
                        delay(wait)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Rings for the current state; returns milliseconds until the next check, null when done. */
    private fun update(entries: List<AlarmEntry>, listening: Listening): Long? {
        val now = clock.now()
        AlarmPolicy.autoEnded(entries, now).forEach {
            lifecycleScope.launch { controller.ended(it.alarmId) }
        }
        val ringing = AlarmPolicy.ringing(entries, now)
        notifications.render(entries, now)
        if (ringing == null || !goForeground(ringing)) {
            AppLog.i(TAG, if (ringing == null) "Nothing rings any more" else "Foreground failed")
            stopRinging()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return null
        }
        val wanted =
            Ring(
                ringing.level,
                AlarmSound.of(ringing.content),
                ringing.alarmId.takeIf { ringing.ringsOnce },
                listening.output,
            )
        // A new alarm with the same sound changes nothing; one with another takes the sound over
        if (ring != wanted) {
            stopRinging()
            startRinging(wanted)
            AppLog.event("alarm", "${ringing.alarmId} ringing: ${ringingWith()}")
            if (BuildConfig.DEV_APP) {
                devTools.alarmStep(ringing.alarmId, "ringing: ${ringingWith()}")
            }
        }
        val next = AlarmPolicy.nextChange(entries, now) ?: return IDLE_CHECK_MILLIS
        return (next - now).coerceAtLeast(1) * 1000
    }

    private fun goForeground(ringing: AlarmEntry?): Boolean {
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            else 0
        val notification =
            ringing?.let(notifications::ringing)
                ?: NotificationCompat.Builder(this, AlarmNotifications.CHANNEL_ACTIVE)
                    .setSmallIcon(R.drawable.ic_notification)
                    .build()
        return try {
            ServiceCompat.startForeground(this, FOREGROUND_ID, notification, type)
            ringingId = ringing?.alarmId
            ringing != null
        } catch (e: RuntimeException) {
            AppLog.w(TAG, "Foreground service not allowed: ${e.javaClass.simpleName}")
            ringing?.let(notifications::showFallback)
            stopSelf()
            false
        }
    }

    private fun startRinging(ring: Ring) {
        this.ring = ring
        val audio = getSystemService(AudioManager::class.java)
        // With headphones only the speaker plays; a device that cannot route keeps its volume
        val speaker =
            if (ring.output == Listening.Output.SPEAKER) Listening.speaker(audio) else null
        when (ring.level) {
            // Rings through silent mode and Do Not Disturb, at full alarm volume
            Level.EMERGENCY -> {
                if (ring.output == Listening.Output.CALL) {
                    startCallTone(ring.once)
                } else {
                    if (ring.output == Listening.Output.NORMAL || speaker != null) {
                        restoreAlarmVolume =
                            restoreAlarmVolume ?: audio.getStreamVolume(AudioManager.STREAM_ALARM)
                        setAlarmVolume(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
                    }
                    startSound(AudioAttributes.USAGE_ALARM, ring, speaker)
                }
                startVibration(alarm = true, once = ring.once)
            }
            // Follows the device profile: ringer volume, vibrate, silent, Do Not Disturb
            Level.ALERT -> {
                val dnd =
                    getSystemService(NotificationManager::class.java).currentInterruptionFilter >
                        NotificationManager.INTERRUPTION_FILTER_ALL
                if (!dnd) {
                    when (audio.ringerMode) {
                        AudioManager.RINGER_MODE_NORMAL -> {
                            if (ring.output == Listening.Output.CALL) startCallTone(ring.once)
                            else
                                startSound(
                                    AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
                                    ring,
                                    speaker,
                                )
                            startVibration(alarm = false, once = ring.once)
                        }
                        AudioManager.RINGER_MODE_VIBRATE ->
                            startVibration(alarm = false, once = ring.once)
                    }
                }
            }
            Level.INFO -> Unit
        }
        // Once without a sound to play through, e.g. on vibrate or in a call: done after one
        // vibration
        val onceFor = ring.onceFor
        if (onceFor != null && player == null) {
            ringOut = lifecycleScope.launch {
                delay(VIBRATION_ONCE.sum())
                controller.rangOut(onceFor)
            }
        }
    }

    /** How it rings, for the development build's protocol. */
    private fun ringingWith() =
        when {
            player != null -> "sound"
            callTone != null -> "call tone"
            vibrator != null -> "vibration only"
            else -> "silently"
        }

    /**
     * In a call: a short quiet tone in the call audio now and then, like a second incoming call, at
     * the call's volume. Nothing plays on the speaker.
     */
    private fun startCallTone(once: Boolean) {
        callTone = lifecycleScope.launch {
            val tone =
                try {
                    ToneGenerator(AudioManager.STREAM_VOICE_CALL, CALL_TONE_VOLUME)
                } catch (e: RuntimeException) {
                    AppLog.w(TAG, "Call tone not available: ${e.javaClass.simpleName}")
                    return@launch
                }
            try {
                do {
                    tone.startTone(ToneGenerator.TONE_SUP_CALL_WAITING, CALL_TONE_MILLIS)
                    delay(CALL_TONE_EVERY_MILLIS)
                } while (!once)
            } finally {
                tone.release()
            }
        }
        AppLog.i(TAG, "In a call: discreet tone")
    }

    private fun uri(sound: AlarmSound): Uri? =
        soundUris.of(sound)
            // An own sound not loaded yet: the level's plays now, it is there for the next alarm
            ?: run {
                if (sound is AlarmSound.Own) soundWork.sync()
                null
            }

    /**
     * Plays the chosen sound, else the level's, else a system alarm sound, e.g. for a deleted
     * ringtone. Without any, vibration and the alarm screen remain.
     */
    private fun startSound(usage: Int, ring: Ring, device: AudioDeviceInfo?) {
        val default = AlarmNotifications.rawSound(this, AlarmSound.default(ring.level).resource)
        player =
            listOfNotNull(uri(ring.sound), default, systemAlarmSound())
                .distinct()
                .firstNotNullOfOrNull { play(usage, it, ring.onceFor, device) }
        if (player == null) {
            AppLog.w(TAG, "No alarm sound could be played")
            return
        }
        requestFocus(usage)
        AppLog.i(TAG, "Alarm sound started" + if (device != null) " on the speaker" else "")
    }

    /**
     * Music and other sounds pause while the alarm plays, also in headphones, which get nothing.
     */
    private fun requestFocus(usage: Int) {
        val request =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).build())
                .setOnAudioFocusChangeListener {}
                .build()
        getSystemService(AudioManager::class.java).requestAudioFocus(request)
        focus = request
    }

    /** Loops, or plays once through for [onceFor], which then rang out. */
    private fun play(
        usage: Int,
        uri: Uri,
        onceFor: String?,
        device: AudioDeviceInfo?,
    ): SoundPlayer? =
        SoundPlayer.start(
            this,
            uri,
            usage,
            loop = onceFor == null,
            wakeLock = true,
            device = device,
            onDone = { onceFor?.let { lifecycleScope.launch { controller.rangOut(it) } } },
            // A broken player stops silently; start a new one instead of falling quiet
            onError = {
                AppLog.w(TAG, "Alarm sound failed, restarting it")
                ring?.let {
                    stopRinging()
                    startRinging(it)
                }
            },
        )

    /** The first alarm sound that comes with the system, independent of the user's choice. */
    private fun systemAlarmSound(): Uri? =
        try {
            RingtoneManager(this)
                .apply { setType(RingtoneManager.TYPE_ALARM) }
                .let { manager ->
                    manager.cursor.use { if (it.moveToFirst()) manager.getRingtoneUri(0) else null }
                }
        } catch (_: RuntimeException) {
            null
        }

    private fun setAlarmVolume(volume: Int) {
        try {
            getSystemService(AudioManager::class.java)
                .setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
        } catch (_: SecurityException) {
            // Some Do Not Disturb modes refuse volume changes; the alarm still plays at the current
            // volume
        }
    }

    private fun startVibration(alarm: Boolean, once: Boolean = false) {
        val vibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            }
        val effect =
            if (once) VibrationEffect.createWaveform(VIBRATION_ONCE, -1)
            else VibrationEffect.createWaveform(VIBRATION_PATTERN, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val usage =
                if (alarm) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_RINGTONE
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else {
            val usage =
                if (alarm) AudioAttributes.USAGE_ALARM
                else AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(usage).build())
        }
        this.vibrator = vibrator
        // One that ran once is not repeated when the screen turns off
        vibratingAlarm = alarm.takeUnless { once }
    }

    private fun stopRinging() {
        if (ring != null) AppLog.i(TAG, "Alarm sound stopped")
        ring = null
        ringOut?.cancel()
        ringOut = null
        player?.release()
        player = null
        callTone?.cancel()
        callTone = null
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
        vibrator?.cancel()
        vibrator = null
        vibratingAlarm = null
        restoreAlarmVolume?.let(::setAlarmVolume)
        restoreAlarmVolume = null
    }

    override fun onDestroy() {
        if (watching) unregisterReceiver(screenOff)
        listening?.stop()
        stopRinging()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmService"
        private const val FOREGROUND_ID = 1
        /** Nothing will change on its own; a safety check now and then. */
        private const val IDLE_CHECK_MILLIS = 60_000L
        private val VIBRATION_PATTERN = longArrayOf(0, 800, 400)
        /** For an alarm that rings once: short, like a notification. */
        private val VIBRATION_ONCE = longArrayOf(0, 400, 200, 400)
        /** Of the call's volume, 0 to 100. */
        private const val CALL_TONE_VOLUME = 60
        private const val CALL_TONE_MILLIS = 600
        private const val CALL_TONE_EVERY_MILLIS = 5000L

        fun intent(context: Context): Intent = Intent(context, AlarmService::class.java)
    }
}

/**
 * What the service plays: a new alarm restarts nothing unless this changes, a call starting or
 * headphones coming do.
 */
private data class Ring(
    val level: Level,
    val sound: AlarmSound,
    val onceFor: String?,
    val output: Listening.Output,
) {
    val once: Boolean
        get() = onceFor != null
}
