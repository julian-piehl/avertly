package de.rimuru.avertly.data.alarms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.di.preferencesStore
import de.rimuru.avertly.domain.alarm.AlarmEntry
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** docs/technical/android-app.md#alarms, docs/technical/security.md */
// Robolectric for android.util.Log
@RunWith(AndroidJUnit4::class)
class ActiveAlarmsTest {
    private val dir: File = Files.createTempDirectory("alarms").toFile()
    private val file = File(dir, "alarms.preferences_pb")
    private val aead: Aead =
        AeadConfig.register().let {
            KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }
    private val scopes = mutableListOf<CoroutineScope>()

    /** A new store on the same file, like the app after its process was killed. */
    private fun store(key: Aead = aead): ActiveAlarms {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also(scopes::add)
        return ActiveAlarms(preferencesStore(scope) { file }, key)
    }

    private val fire =
        AlarmEntry(
            AlarmContent("fire", "type", Level.EMERGENCY, "Fire in the kitchen", null, 0),
            10,
        )

    /** Stops the first store and waits until it released the file, which a new one needs. */
    private suspend fun closeFirst() = scopes.removeFirst().coroutineContext.job.cancelAndJoin()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    @Test
    fun `alarms survive the process, encrypted on disk`() = runTest {
        val first = store()
        first.update { it + fire }
        first.change("fire") { it.copy(acknowledgedAt = 20) }
        closeFirst()

        assertEquals(listOf(fire.copy(acknowledgedAt = 20)), store().load())
        assertFalse("Fire in the kitchen" in file.readBytes().decodeToString())
    }

    @Test
    fun `an unreadable store starts empty`() = runTest {
        store().update { it + fire }
        closeFirst()
        val otherKey =
            KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        assertEquals(emptyList<AlarmEntry>(), store(otherKey).load())
    }

    @Test
    fun `a damaged file starts empty and works again`() = runTest {
        file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        val alarms = store()
        assertEquals(emptyList<AlarmEntry>(), alarms.load())
        alarms.update { it + fire }
        closeFirst()
        assertEquals(listOf(fire), store().load())
    }

    @Test
    fun `an alarm stays active when saving fails`() = runTest {
        val full =
            object : DataStore<Preferences> {
                override val data = flowOf(emptyPreferences())

                override suspend fun updateData(
                    transform: suspend (t: Preferences) -> Preferences
                ): Preferences = throw IOException("No space left on device")
            }
        val alarms = ActiveAlarms(full, aead)
        alarms.update { it + fire }
        assertEquals(listOf(fire), alarms.entries.value)
    }
}
