package de.rimuru.avertly.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.ProtocolJson
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Short-lived foreground service that rings: ramping alarm sound and vibration until stopped. */
@AndroidEntryPoint
class AlarmService : LifecycleService() {
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var activeAlarm: ActiveAlarmState

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var restoreAlarmVolume: Int? = null
    private var timers: Job? = null

    /** Like an incoming call: a banner becomes the full-screen alarm once the screen turns off. */
    private val screenOff =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                activeAlarm.current.value?.let {
                    notifications.showAlarmScreen(it.alarm, it.delaySeconds)
                }
            }
        }
    private var screenOffRegistered = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_RING -> {
                val alarm =
                    ProtocolJson.decodeFromString(
                        AlarmContent.serializer(),
                        intent.getStringExtra(EXTRA_ALARM)!!,
                    )
                ring(alarm, intent.getLongExtra(EXTRA_DELAY, 0))
            }
            ACTION_STOP -> {
                val alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
                if (alarmId == null || alarmId == activeAlarm.current.value?.alarm?.alarmId)
                    stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun ring(alarm: AlarmContent, delaySeconds: Long) {
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            else 0
        // Set before the notification so the alarm screen finds it when the full-screen intent
        // fires
        activeAlarm.set(ActiveAlarm(alarm, delaySeconds))
        try {
            ServiceCompat.startForeground(
                this,
                FOREGROUND_ID,
                notifications.alarm(alarm, delaySeconds),
                type,
            )
        } catch (_: RuntimeException) {
            notifications.showFallback(alarm, delaySeconds)
            stopSelf()
            return
        }
        stopRinging()
        if (!screenOffRegistered) {
            ContextCompat.registerReceiver(
                this,
                screenOff,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            screenOffRegistered = true
        }
        startSound()
        startVibration()
        timers = lifecycleScope.launch {
            launch { rampVolume() }
            alarm.autoEndAfter?.let {
                delay(it * 1000L)
                stopSelf()
            }
        }
    }

    private fun startSound() {
        val audio = getSystemService(AudioManager::class.java)
        // Emergency rings through silent mode: the alarm stream must not be muted
        val stream = AudioManager.STREAM_ALARM
        restoreAlarmVolume = restoreAlarmVolume ?: audio.getStreamVolume(stream)
        setAlarmVolume(audio.getStreamMaxVolume(stream))
        player =
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmService, AlarmNotifications.alarmSound(this@AlarmService))
                setWakeMode(this@AlarmService, PowerManager.PARTIAL_WAKE_LOCK)
                isLooping = true
                setVolume(RAMP_START, RAMP_START)
                prepare()
                start()
            }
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

    private fun startVibration() {
        val vibrator =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            }
        val effect = VibrationEffect.createWaveform(VIBRATION_PATTERN, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(
                effect,
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
            )
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
        this.vibrator = vibrator
    }

    private fun stopRinging() {
        timers?.cancel()
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    override fun onDestroy() {
        if (screenOffRegistered) unregisterReceiver(screenOff)
        stopRinging()
        restoreAlarmVolume?.let(::setAlarmVolume)
        activeAlarm.set(null)
        super.onDestroy()
    }

    companion object {
        private const val ACTION_RING = "de.rimuru.avertly.action.RING"
        private const val ACTION_STOP = "de.rimuru.avertly.action.STOP"
        private const val EXTRA_ALARM = "alarm"
        private const val EXTRA_DELAY = "delay"
        private const val EXTRA_ALARM_ID = "alarm_id"
        private const val FOREGROUND_ID = 1
        private const val RAMP_START = 0.1f
        private const val RAMP_MILLIS = 10_000L
        private const val RAMP_STEP_MILLIS = 250L
        private val VIBRATION_PATTERN = longArrayOf(0, 800, 400)

        fun ringIntent(context: Context, alarm: AlarmContent, delaySeconds: Long): Intent =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_RING)
                .putExtra(
                    EXTRA_ALARM,
                    ProtocolJson.encodeToString(AlarmContent.serializer(), alarm),
                )
                .putExtra(EXTRA_DELAY, delaySeconds)

        fun stopIntent(context: Context, alarmId: String?): Intent =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_ALARM_ID, alarmId)
    }
}
