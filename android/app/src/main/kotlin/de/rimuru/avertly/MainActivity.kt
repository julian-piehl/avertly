package de.rimuru.avertly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.alarm.ActiveAlarmState
import de.rimuru.avertly.ui.alarm.AlarmActivity
import de.rimuru.avertly.ui.setup.SetupScreen
import de.rimuru.avertly.ui.theme.AvertlyTheme
import javax.inject.Inject
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var activeAlarm: ActiveAlarmState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AvertlyTheme { SetupScreen() } }
        showRingingAlarm()
    }

    /**
     * Opens the alarm screen while an alarm rings: the test alarm, and the way to stop an alarm
     * whose notification Android hides because notifications are not allowed.
     */
    private fun showRingingAlarm() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                activeAlarm.current.filterNotNull().collect {
                    startActivity(
                        AlarmActivity.intent(this@MainActivity, it.alarm, it.delaySeconds, true)
                    )
                }
            }
        }
    }
}
