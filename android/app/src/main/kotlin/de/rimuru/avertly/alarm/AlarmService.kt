package de.rimuru.avertly.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.alarm.AlarmSound
import de.rimuru.avertly.domain.push.Clock
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that rings while an alarm has ring time left: one sound for all alarms, never
 * restarted by a new one. It follows the active alarms and stops once nothing rings.
 */
@AndroidEntryPoint
class AlarmService : LifecycleService() {
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var alarms: ActiveAlarms
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var clock: Clock

    /** What plays, or null while silent. */
    private var ring: Ring? = null
    // Whether it vibrates in a loop, and as an alarm or a ringtone
    private var vibratingAlarm: Boolean? = null
    private var ringOut: Job? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var restoreAlarmVolume: Int? = null
    private var ramp: Job? = null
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
            lifecycleScope.launch {
                alarms.load()
                alarms.entries.collectLatest { entries ->
                    while (true) {
                        val wait = update(entries) ?: break
                        delay(wait)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Rings for the current state; returns milliseconds until the next check, null when done. */
    private fun update(entries: List<AlarmEntry>): Long? {
        val now = clock.now()
        AlarmPolicy.autoEnded(entries, now).forEach {
            lifecycleScope.launch { controller.ended(it.alarmId) }
        }
        val ringing = AlarmPolicy.ringing(entries, now)
        notifications.render(entries, now)
        if (ringing == null || !goForeground(ringing)) {
            Log.i(TAG, if (ringing == null) "Nothing rings any more" else "Foreground failed")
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
            )
        // A new alarm with the same sound changes nothing; one with another takes the sound over
        if (ring != wanted) {
            stopRinging()
            startRinging(wanted)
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
            Log.w(TAG, "Foreground service not allowed: ${e.javaClass.simpleName}")
            ringing?.let(notifications::showFallback)
            stopSelf()
            false
        }
    }

    private fun startRinging(ring: Ring) {
        this.ring = ring
        when (ring.level) {
            // Rings through silent mode and Do Not Disturb, at full alarm volume
            Level.EMERGENCY -> {
                val audio = getSystemService(AudioManager::class.java)
                restoreAlarmVolume =
                    restoreAlarmVolume ?: audio.getStreamVolume(AudioManager.STREAM_ALARM)
                setAlarmVolume(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
                startSound(AudioAttributes.USAGE_ALARM, ring)
                startVibration(alarm = true, once = ring.once)
            }
            // Follows the phone profile: ringer volume, vibrate, silent, Do Not Disturb
            Level.ALERT -> {
                val dnd =
                    getSystemService(NotificationManager::class.java).currentInterruptionFilter >
                        NotificationManager.INTERRUPTION_FILTER_ALL
                if (!dnd) {
                    when (getSystemService(AudioManager::class.java).ringerMode) {
                        AudioManager.RINGER_MODE_NORMAL -> {
                            startSound(AudioAttributes.USAGE_NOTIFICATION_RINGTONE, ring)
                            startVibration(alarm = false, once = ring.once)
                        }
                        AudioManager.RINGER_MODE_VIBRATE ->
                            startVibration(alarm = false, once = ring.once)
                    }
                }
            }
            Level.INFO -> Unit
        }
        // Once without a sound to play through, e.g. on vibrate: done after one vibration
        val onceFor = ring.onceFor
        if (onceFor != null && player == null) {
            ringOut = lifecycleScope.launch {
                delay(VIBRATION_ONCE.sum())
                controller.rangOut(onceFor)
            }
        }
    }

    /** The phone's or the app's sound; an own sound comes with its store. */
    private fun uri(sound: AlarmSound): Uri? =
        when (sound) {
            is AlarmSound.Bundled -> AlarmNotifications.rawSound(this, sound.resource)
            AlarmSound.PhoneAlarm ->
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            AlarmSound.PhoneRingtone ->
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE)
            is AlarmSound.Own -> null
        }

    /**
     * Plays the chosen sound, else the level's, else a system alarm sound, e.g. for a deleted
     * ringtone. Without any, vibration and the alarm screen remain.
     */
    private fun startSound(usage: Int, ring: Ring) {
        val default = AlarmNotifications.rawSound(this, AlarmSound.default(ring.level).resource)
        player =
            listOfNotNull(uri(ring.sound), default, systemAlarmSound())
                .distinct()
                .firstNotNullOfOrNull { play(usage, it, ring.onceFor) }
        if (player == null) {
            Log.w(TAG, "No alarm sound could be played")
            return
        }
        Log.i(TAG, "Alarm sound started")
        ramp = lifecycleScope.launch { rampVolume() }
    }

    /** Loops, or plays once through for [onceFor], which then rang out. */
    private fun play(usage: Int, uri: Uri, onceFor: String?): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmService, uri)
                setWakeMode(this@AlarmService, PowerManager.PARTIAL_WAKE_LOCK)
                isLooping = onceFor == null
                if (onceFor != null) {
                    setOnCompletionListener {
                        lifecycleScope.launch { controller.rangOut(onceFor) }
                    }
                }
                setVolume(RAMP_START, RAMP_START)
                // A broken player stops silently; start a new one instead of falling quiet
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "Alarm sound failed ($what, $extra), restarting it")
                    ring?.let {
                        stopRinging()
                        startRinging(it)
                    }
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            // IOException, IllegalStateException, SecurityException and others from the source
            Log.w(TAG, "Alarm sound not playable: ${e.javaClass.simpleName}")
            player.release()
            null
        }
    }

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

    private suspend fun rampVolume() {
        val steps = (RAMP_MILLIS / RAMP_STEP_MILLIS).toInt()
        for (step in 1..steps) {
            delay(RAMP_STEP_MILLIS)
            val volume = RAMP_START + (1f - RAMP_START) * step / steps
            player?.setVolume(volume, volume)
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
        if (ring != null) Log.i(TAG, "Alarm sound stopped")
        ring = null
        ramp?.cancel()
        ringOut?.cancel()
        ringOut = null
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
        vibratingAlarm = null
        restoreAlarmVolume?.let(::setAlarmVolume)
        restoreAlarmVolume = null
    }

    override fun onDestroy() {
        if (watching) unregisterReceiver(screenOff)
        stopRinging()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmService"
        private const val FOREGROUND_ID = 1
        private const val RAMP_START = 0.1f
        private const val RAMP_MILLIS = 10_000L
        private const val RAMP_STEP_MILLIS = 250L
        /** Nothing will change on its own; a safety check now and then. */
        private const val IDLE_CHECK_MILLIS = 60_000L
        private val VIBRATION_PATTERN = longArrayOf(0, 800, 400)
        /** For an alarm that rings once: short, like a notification. */
        private val VIBRATION_ONCE = longArrayOf(0, 400, 200, 400)

        fun intent(context: Context): Intent = Intent(context, AlarmService::class.java)
    }
}

/** What the service plays: a new alarm restarts nothing unless this changes. */
private data class Ring(val level: Level, val sound: AlarmSound, val onceFor: String?) {
    val once: Boolean
        get() = onceFor != null
}
