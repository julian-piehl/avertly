package de.rimuru.avertly.data.keys

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyStorageTest {
    private val dir: File = Files.createTempDirectory("keys").toFile()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var now = 1_765_000_000L
    private val aead: Aead =
        AeadConfig.register().let {
            KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM"))
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }
    private val storage =
        KeyStorage(
            PreferenceDataStoreFactory.create(scope = scope) { File(dir, "keys.preferences_pb") },
            aead,
        ) {
            now
        }

    private val old = InstallationKey("oldoldoldol", ByteArray(32) { 1 })
    private val new = InstallationKey("newnewnewne", ByteArray(32) { 2 })

    @After
    fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    @Test
    fun `the old key decrypts until HA confirmed the switch, then for an hour`() = runTest {
        storage.save(old)
        storage.rotate(new)
        assertEquals(new.kid, storage.kid())
        now += 24 * 60 * 60
        assertEquals(setOf(old.kid, new.kid), storage.keys().keys)

        storage.confirmed()
        now += 60 * 60 - 1
        assertEquals(setOf(old.kid, new.kid), storage.keys().keys)
        now += 1
        assertEquals(setOf(new.kid), storage.keys().keys)
    }

    @Test
    fun `rotating to the current key keeps no second one`() = runTest {
        storage.save(new)
        storage.rotate(new)
        assertEquals(setOf(new.kid), storage.keys().keys)
    }
}
