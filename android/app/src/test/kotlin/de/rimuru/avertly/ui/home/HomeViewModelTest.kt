package de.rimuru.avertly.ui.home

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.LocalData
import de.rimuru.avertly.data.alarms.AlarmTester
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.installation.VersionCheck
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.server.AnsweringAddress
import de.rimuru.avertly.data.server.ConnectionTest
import de.rimuru.avertly.data.server.HomeMonitor
import de.rimuru.avertly.data.server.NetworkMonitor
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class HomeViewModelTest : AppTest() {
    @Inject lateinit var settings: ServerSettings
    @Inject lateinit var home: HomeMonitor
    @Inject lateinit var network: NetworkMonitor
    @Inject lateinit var session: Session
    @Inject lateinit var keys: KeyStorage
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var tester: AlarmTester
    @Inject lateinit var connectionTest: ConnectionTest
    @Inject lateinit var answering: AnsweringAddress
    @Inject lateinit var localData: LocalData
    @Inject lateinit var crashes: Crashes
    @Inject lateinit var versions: VersionCheck

    private fun viewModel() =
        HomeViewModel(
            settings,
            home,
            network,
            session,
            installation,
            keys,
            controller,
            tester,
            clock,
            connectionTest,
            answering,
            localData,
            crashes,
            versions,
        )

    @Test
    fun `HA unreachable for 48 hours becomes a problem also while the screen stays open`() = test {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.longUnreachable.collect {} }
        settle()

        passTime(48 * 3600L - 60)
        assertFalse(viewModel.longUnreachable.value)

        passTime(120)
        assertTrue(viewModel.longUnreachable.value)
    }

    @Test
    fun `signing out removes the device in HA, then everything here`() = test {
        val viewModel = viewModel()
        viewModel.signOut()
        settle()

        assertFalse(ha.knowsInstallation)
        assertNull(installation.local.first().id)
        assertFalse(session.signedIn.first())
        assertEquals(SignOutState.IDLE, viewModel.signOutState.value)
    }

    @Test
    fun `without HA, signing out keeps everything until the user resets anyway`() = test {
        val viewModel = viewModel()
        ha.reachable = false
        viewModel.signOut()
        settle()

        assertEquals(SignOutState.NOT_REMOVED, viewModel.signOutState.value)
        assertNotNull(installation.local.first().id)

        viewModel.signOut(anyway = true)
        settle()
        assertNull(installation.local.first().id)
        assertTrue(ha.knowsInstallation)
    }
}
