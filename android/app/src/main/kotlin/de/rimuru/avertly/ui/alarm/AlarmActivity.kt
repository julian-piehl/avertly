package de.rimuru.avertly.ui.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showAboveLockScreen()
        if (savedInstanceState == null) request = AlarmRequest.of(intent)
        setContent {
            AvertlyTheme {
                val pages by viewModel.pages.collectAsStateWithLifecycle()
                pages?.let {
                    AlarmScreen(
                        pages = it,
                        request = request,
                        onDisplayed = viewModel::displayed,
                        onAcknowledge = { id -> viewModel.acknowledge(id) },
                        onAcknowledgeAll = { viewModel.acknowledgeAll() },
                        onEnd = { id -> viewModel.endForEveryone(id) },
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
    }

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

        /**
         * Opens the alarm screen; [alarmId] picks the page, null shows the front alarm. With
         * [review], an alarm already acknowledged on this phone is shown too; [confirmEnd] asks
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
