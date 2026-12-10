package de.rimuru.avertly.data.installation

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.testing.AppTest
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the app knows of HA while HA cannot be reached: docs/technical/android-app.md. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class InstallationRepositoryTest : AppTest() {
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
    fun `signing out removes the phone in HA`() = test {
        installation.refresh()

        assertTrue(installation.removeInHa())
        assertFalse(ha.knowsInstallation)
    }

    @Test
    fun `a phone HA cannot be told about is reported, so the user can remove it there`() = test {
        installation.refresh()
        ha.reachable = false

        assertFalse(installation.removeInHa())
        assertTrue(ha.knowsInstallation)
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
