package de.rimuru.avertly.ui.alarm

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.ui.theme.AvertlyTheme
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Full-screen alarm above the lock screen, for all active alarms. */
@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {
    private val viewModel: AlarmViewModel by viewModels()
    private var request by mutableStateOf<AlarmRequest?>(null)
    private var ringing = false
    private val proximity: PowerManager.WakeLock? by lazy {
        val power = getSystemService(PowerManager::class.java)
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
            power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, PROXIMITY_TAG)
        else null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light icons in the system bars: the alarm screen is dark in light mode too
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        showAboveLockScreen()
        if (savedInstanceState == null) request = AlarmRequest.of(intent)
        setContent {
            AvertlyTheme(alarm = true) {
                val pages by viewModel.pages.collectAsStateWithLifecycle()
                pages?.let {
                    AlarmScreen(
                        pages = it,
                        request = request,
                        onDisplayed = viewModel::displayed,
                        onAcknowledge = { id -> viewModel.acknowledge(id) },
                        // For the whole household, so not by whoever holds the locked device
                        onEnd = { id -> whenUnlocked { viewModel.endForEveryone(id) } },
                        onClose = ::finish,
                    )
                }
            }
        }
        lifecycleScope.launch {
            // Nothing left to show: every alarm was acknowledged or has ended
            viewModel.pages.filterNotNull().first { it.isEmpty() }
            finish()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.refreshWhileVisible() }
        }
        lifecycleScope.launch {
            viewModel.pages.filterNotNull().collect { pages ->
                ringing = pages.any { !it.acknowledged }
            }
        }
    }

    /**
     * In a pocket or bag the screen turns off like during a device call, so nothing can be touched;
     * taken out, it turns on again. The power button turns it on even while covered, and Android
     * then ignores the sensor until it changes, so a faulty sensor cannot keep the screen dark.
     */
    override fun onStart() {
        super.onStart()
        proximity?.takeUnless { it.isHeld }?.acquire(PROXIMITY_TIMEOUT_MS)
    }

    override fun onStop() {
        proximity?.takeIf { it.isHeld }?.release()
        super.onStop()
    }

    /**
     * Volume buttons pressed in a pocket must not turn an alarm down; acknowledging silences it.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (ringing && keyCode in VOLUME_KEYS) true else super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
        if (ringing && keyCode in VOLUME_KEYS) true else super.onKeyUp(keyCode, event)

    /** singleTask: a newer alarm or a notification tap arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.focus(
            intent.getStringExtra(EXTRA_ALARM_ID),
            intent.getBooleanExtra(EXTRA_REVIEW, false),
        )
        request = AlarmRequest.of(intent)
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
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_REVIEW = "review"
        const val EXTRA_CONFIRM_END = "confirm_end"
        private const val PROXIMITY_TAG = "avertly:alarm-proximity"
        // Longer than any alarm rings; released when the screen goes away anyway
        private const val PROXIMITY_TIMEOUT_MS = 60 * 60_000L
        private val VOLUME_KEYS =
            setOf(
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE,
            )

        /**
         * Opens the alarm screen; [alarmId] picks the page, null shows the front alarm. With
         * [review], an alarm already acknowledged on this device is shown too; [confirmEnd] asks
         * right away whether to end it for everyone.
         */
        fun intent(
            context: Context,
            alarmId: String?,
            review: Boolean = false,
            confirmEnd: Boolean = false,
        ): Intent =
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .putExtra(EXTRA_REVIEW, review)
                .putExtra(EXTRA_CONFIRM_END, confirmEnd)
    }
}

/** What a notification asked the screen for: which alarm to show, whether to ask to end it. */
data class AlarmRequest(val alarmId: String?, val confirmEnd: Boolean) {
    companion object {
        fun of(intent: Intent) =
            AlarmRequest(
                intent.getStringExtra(AlarmActivity.EXTRA_ALARM_ID),
                intent.getBooleanExtra(AlarmActivity.EXTRA_CONFIRM_END, false),
            )
    }
}

/**
 * Runs [action] at once on an unlocked device; on a locked one Android asks to unlock first, and it
 * runs only once that succeeded (docs/technical/security.md#android).
 */
internal fun Activity.whenUnlocked(action: () -> Unit) {
    val keyguard = getSystemService(KeyguardManager::class.java)
    if (!keyguard.isKeyguardLocked) {
        action()
        return
    }
    keyguard.requestDismissKeyguard(
        this,
        object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = action()
        },
    )
}
