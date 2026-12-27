package de.rimuru.avertly.ui.home

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.LocalData
import de.rimuru.avertly.data.alarms.AlarmTester
import de.rimuru.avertly.data.auth.LoginTarget
import de.rimuru.avertly.data.auth.PendingLogin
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
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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

    @Test
    fun `the user's picture is fetched again only when HA names another one`() = test {
        ha.userPicture = "/api/image/serve/robin/512x512"
        ha.pictureBytes = png()
        signIn()
        val viewModel = viewModel()
        viewModel.refresh()
        settle()
        viewModel.refresh()
        settle()
        assertEquals(listOf("/api/image/serve/robin/512x512"), ha.downloads)
        assertNotNull(viewModel.picture.value)

        ha.userPicture = "/api/image/serve/sam/512x512"
        viewModel.refresh()
        settle()
        assertEquals(2, ha.downloads.size)
    }

    /** Only the login goes over the network, to a server that hands out tokens. */
    private suspend fun signIn() =
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .body(
                        """{"access_token":"access","expires_in":1800,"token_type":"Bearer",""" +
                            """"refresh_token":"refresh"}"""
                    )
                    .build()
            )
            val base = server.url("/").toString().trimEnd('/')
            session.signIn(PendingLogin(LoginTarget(base), "state", "v".repeat(43)), "code")
        }

    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            .toByteArray()
    }
}
