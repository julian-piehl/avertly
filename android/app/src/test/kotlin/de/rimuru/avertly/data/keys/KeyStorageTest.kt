package de.rimuru.avertly.data.keys

import app.cash.turbine.test
import de.rimuru.avertly.di.preferencesStore
import de.rimuru.avertly.testing.TestAead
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
    private val aead = TestAead()
    private val storage =
        KeyStorage(
            preferencesStore(scope) { File(dir, "keys.preferences_pb") },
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

    @Test
    fun `a key the Keystore can no longer open counts as missing until HA's replaces it`() =
        runTest {
            storage.save(old)
            aead.loseKeyset()
            assertEquals(emptyMap<String, ByteArray>(), storage.keys())
            assertEquals(null, storage.kid())
            // What the key check does with a missing key
            storage.rotate(new)
            assertEquals(setOf(new.kid), storage.keys().keys)
        }

    @Test
    fun `the shown key follows a renewal`() = runTest {
        storage.save(old)
        storage.info.test {
            assertEquals(KeyInfo(old.kid, now), awaitItem())
            now += 60
            storage.rotate(new)
            assertEquals(KeyInfo(new.kid, now), awaitItem())
        }
    }
}
