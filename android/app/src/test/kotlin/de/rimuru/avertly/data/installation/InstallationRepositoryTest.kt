package de.rimuru.avertly.data.installation

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the app knows of HA while HA cannot be reached: docs/technical/app/screens.md#home-screen.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class InstallationRepositoryTest : AppTest() {
    @Inject lateinit var settings: ServerSettings

    @Test
    fun `HA's last answer stays while HA cannot be reached`() = test {
        val answer = installation.refresh()
        val contact = installation.lastContact.first()

        ha.reachable = false
        clock.now += 60
        val error = runCatching { installation.refresh() }.exceptionOrNull()

        assertTrue(error is SetupError.Network)
        assertEquals(answer, installation.lastKnown())
        assertEquals(contact, installation.lastContact.first())
    }

    @Test
    fun `signing out removes the device in HA`() = test {
        installation.refresh()

        assertTrue(installation.removeInHa())
        assertFalse(ha.knowsInstallation)
    }

    @Test
    fun `a device HA cannot be told about is reported, so the user can remove it there`() = test {
        installation.refresh()
        ha.reachable = false

        assertFalse(installation.removeInHa())
        assertTrue(ha.knowsInstallation)
    }

    @Test
    fun `after setup a new Home Assistant Link waits for the user's OK`() = test {
        ha.remoteUiUrl = "https://abc.ui.nabu.casa"
        installation.refresh()
        assertEquals("https://abc.ui.nabu.casa", settings.config.first().linkUrl)

        installation.setSetupDone(true)
        ha.remoteUiUrl = "https://attacker.ui.nabu.casa"
        installation.refresh()

        val config = settings.config.first()
        assertEquals("https://abc.ui.nabu.casa", config.linkUrl)
        assertEquals("https://attacker.ui.nabu.casa", config.proposed?.link)
    }

    @Test
    fun `an installation HA removed is forgotten`() = test {
        installation.refresh()
        ha.knowsInstallation = false

        assertNull(installation.refresh())

        assertNull(installation.lastKnown())
        assertEquals(false, installation.local.first().paired)
    }
}
