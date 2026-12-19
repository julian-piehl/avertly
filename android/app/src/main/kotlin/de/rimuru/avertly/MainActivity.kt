package de.rimuru.avertly

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmWork
import de.rimuru.avertly.data.auth.LoginCoordinator
import de.rimuru.avertly.data.health.SelfTest
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.ui.alarm.AlarmActivity
import de.rimuru.avertly.ui.home.HomeScreen
import de.rimuru.avertly.ui.home.HomeViewModel
import de.rimuru.avertly.ui.setup.SetupScreen
import de.rimuru.avertly.ui.theme.AvertlyTheme
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var alarms: ActiveAlarms
    @Inject lateinit var work: AlarmWork
    @Inject lateinit var clock: Clock
    @Inject lateinit var login: LoginCoordinator
    @Inject lateinit var installation: InstallationRepository
    @Inject lateinit var selfTest: SelfTestWork
    @Inject lateinit var selfTestChecks: SelfTest

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLoginCallback(intent)
        setContent { AvertlyTheme { AppRoot() } }
        showRingingAlarm()
    }

    override fun onStart() {
        super.onStart()
        // Alarms may have started or ended while the app was not running
        work.sync()
        // HA may be reachable again: what waits for it goes now, not after its backoff
        lifecycleScope.launch { work.retryWaiting() }
        // Also on return from the settings, where a problem may just have been fixed: the
        // notification follows at once, HA once online
        lifecycleScope.launch { selfTestChecks.check() }
        selfTest.now()
    }

    /** singleTask: the login callback arrives here and closes the Custom Tab above. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLoginCallback(intent)
    }

    private fun handleLoginCallback(intent: Intent) {
        val uri = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        // Anything not matching the pending login is dropped inside
        login.handleCallback(uri.scheme, uri.path, uri::getQueryParameter)
    }

    @Composable
    private fun AppRoot() {
        val setupDone by remember {
            installation.local.map { it.setupDone }
        }
            .collectAsStateWithLifecycle(null)
        when (setupDone) {
            null -> Unit
            false -> SetupScreen(onDone = {})
            true -> {
                HomeScreen(hiltViewModel<HomeViewModel>())
            }
        }
    }

    /**
     * Opens the alarm screen while an alarm rings: the test alarm, and the way to stop an alarm
     * whose notification Android hides because notifications are not allowed.
     */
    private fun showRingingAlarm() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                alarms.entries
                    .map { AlarmPolicy.ringing(it, clock.now())?.alarmId }
                    .distinctUntilChanged()
                    .filterNotNull()
                    .collect { startActivity(AlarmActivity.intent(this@MainActivity, it)) }
            }
        }
    }
}
