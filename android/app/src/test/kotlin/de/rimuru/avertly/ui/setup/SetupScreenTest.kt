package de.rimuru.avertly.ui.setup

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.alarms.AlarmTester
import de.rimuru.avertly.data.auth.LoginCoordinator
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.server.ConnectionTest
import de.rimuru.avertly.data.server.HomeMonitor
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.domain.setup.PairingCodes
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The setup screen: docs/technical/system/login.md#setup-flow. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SetupScreenTest : AppTest() {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Inject lateinit var settings: ServerSettings
    @Inject lateinit var connectionTest: ConnectionTest
    @Inject lateinit var login: LoginCoordinator
    @Inject lateinit var session: Session
    @Inject lateinit var pairingCodes: PairingCodes
    @Inject lateinit var keys: KeyStorage
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var tester: AlarmTester
    @Inject lateinit var home: HomeMonitor

    private fun viewModel() =
        SetupViewModel(
            settings,
            connectionTest,
            login,
            session,
            installation,
            pairingCodes,
            keys,
            controller,
            tester,
            home,
            clock,
        )

    private suspend fun TestScope.idle() {
        settle()
        compose.waitForIdle()
    }

    @Test
    fun `recreating the screen keeps the setup on its step`() = test {
        val viewModel = viewModel()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { SetupScreen(onDone = {}, viewModel = viewModel) }
        idle()
        viewModel.go(Step.TEST)
        idle()

        // The activity is recreated, e.g. on rotation; the view model stays
        restoration.emulateSavedInstanceStateRestore()
        idle()

        assertEquals(Step.TEST, viewModel.ui.value.step)
    }

    @Test
    fun `leaving a repair ends the trust in setup's network`() = test {
        home.trustForSetup()
        assertTrue(home.isHome(ServerConfig()))
        compose.setContent {
            SetupScreen(onDone = {}, repair = Step.HOME_NETWORK, viewModel = viewModel())
        }
        idle()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        idle()

        assertFalse(home.isHome(ServerConfig()))
    }
}
