package de.rimuru.avertly.data.server

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.di.preferencesStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class ServerSettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val dir: File = Files.createTempDirectory("server").toFile()
    private val store = preferencesStore { File(dir, "server.preferences_pb") }
    private val settings = ServerSettings(store, AlarmNotifications(context))

    private val proposalShown
        get() =
            shadowOf(context.getSystemService(NotificationManager::class.java))
                .allNotifications
                .any {
                    // As the development build, which the tests run on, marks it
                    it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() ==
                        context.getString(
                            R.string.dev_app_title,
                            context.getString(R.string.address_proposal_title),
                        )
                }

    @Test
    fun `addresses HA proposes are announced until seen in the app or decided`() = runTest {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AlarmNotifications(context).createChannels()
        val setUp = ServerConfig(external = AddressSetting(ha = "https://ha.example"))
        settings.update { setUp }
        assertFalse(proposalShown)
        settings.update {
            AddressPolicy.synced(it, null, "https://new.example", null, trusted = false)
        }
        assertTrue(proposalShown)
        // Seen in the app: the notification goes, the proposal stays
        settings.proposalSeen()
        assertFalse(proposalShown)
        assertNotNull(settings.config.first().proposed)
        settings.update { AddressPolicy.synced(it, null, "https://other.example", null, false) }
        assertTrue(proposalShown)
        settings.update(AddressPolicy::decline)
        assertFalse(proposalShown)
    }

    @Test
    fun `addresses stored before following HA per address are kept`() = runTest {
        store.edit {
            it[stringPreferencesKey("config")] =
                """{"internal_url":"http://192.168.1.2:8123","external_url":"https://ha.example",""" +
                    """"manual":true,"home_ssids":["Home"]}"""
        }
        val config = settings.config.first()
        assertEquals("http://192.168.1.2:8123", config.internalUrl)
        assertEquals("https://ha.example", config.externalUrl)
        // Changed by hand before, so neither follows HA now
        assertEquals(true, config.internal.manual && config.external.manual)
        assertEquals(setOf("Home"), config.homeSsids)
    }
}
