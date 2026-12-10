package de.rimuru.avertly.data.server

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.di.preferencesStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServerSettingsTest {
    private val dir: File = Files.createTempDirectory("server").toFile()
    private val store = preferencesStore { File(dir, "server.preferences_pb") }

    @Test
    fun `addresses stored before following HA per address are kept`() = runTest {
        store.edit {
            it[stringPreferencesKey("config")] =
                """{"internal_url":"http://192.168.1.2:8123","external_url":"https://ha.example",""" +
                    """"manual":true,"home_ssids":["Home"]}"""
        }
        val config = ServerSettings(store).config.first()
        assertEquals("http://192.168.1.2:8123", config.internalUrl)
        assertEquals("https://ha.example", config.externalUrl)
        // Changed by hand before, so neither follows HA now
        assertEquals(true, config.internal.manual && config.external.manual)
        assertEquals(setOf("Home"), config.homeSsids)
    }
}
