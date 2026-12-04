package de.rimuru.avertly.ui.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.alarm.ActiveAlarmState
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.ui.theme.AvertlyTheme
import javax.inject.Inject
import kotlinx.coroutines.launch

/** Full-screen alarm above the lock screen. */
@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var activeAlarm: ActiveAlarmState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showAboveLockScreen()
        val alarm =
            ProtocolJson.decodeFromString(
                AlarmContent.serializer(),
                intent.getStringExtra(EXTRA_ALARM)!!,
            )
        val delay = intent.getLongExtra(EXTRA_DELAY, 0)
        val ringing = intent.getBooleanExtra(EXTRA_RINGING, true)
        setContent {
            AvertlyTheme {
                AlarmScreen(
                    alarm,
                    delay,
                    ringing,
                    onAcknowledge = { stop(alarm) },
                    onEnd = { stop(alarm) },
                )
            }
        }
        if (ringing) closeWhenStopped(alarm.alarmId)
    }

    /** Closes once this alarm has rung and was stopped elsewhere, e.g. by an Ended message. */
    private fun closeWhenStopped(alarmId: String) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var seen = false
                activeAlarm.current.collect {
                    if (it?.alarm?.alarmId == alarmId) seen = true else if (seen) finish()
                }
            }
        }
    }

    private fun stop(alarm: AlarmContent) {
        controller.stop(alarm.alarmId)
        finish()
    }

    private fun showAboveLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private const val EXTRA_ALARM = "alarm"
        private const val EXTRA_DELAY = "delay"
        private const val EXTRA_RINGING = "ringing"

        fun intent(
            context: Context,
            alarm: AlarmContent,
            delaySeconds: Long,
            ringing: Boolean,
        ): Intent =
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(
                    EXTRA_ALARM,
                    ProtocolJson.encodeToString(AlarmContent.serializer(), alarm),
                )
                .putExtra(EXTRA_DELAY, delaySeconds)
                .putExtra(EXTRA_RINGING, ringing)
    }
}
