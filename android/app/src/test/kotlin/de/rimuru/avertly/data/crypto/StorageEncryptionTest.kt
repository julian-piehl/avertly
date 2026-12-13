package de.rimuru.avertly.data.crypto

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** docs/technical/security.md#tokens-app. Robolectric has no Android Keystore. */
@RunWith(AndroidJUnit4::class)
class StorageEncryptionTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun works(encryption: StorageEncryption) {
        val sealed = encryption.aead.encrypt(byteArrayOf(1, 2, 3), byteArrayOf())
        assertArrayEquals(byteArrayOf(1, 2, 3), encryption.aead.decrypt(sealed, byteArrayOf()))
    }

    @Test
    fun `without the Keystore it still works, but says so`() {
        val encryption = StorageEncryption.open(context)
        works(encryption)
        assertFalse(encryption.keystore)
    }

    @Test
    fun `an unusable keyset is replaced instead of failing every start`() {
        context
            .getSharedPreferences("avertly_keyset", Context.MODE_PRIVATE)
            .edit()
            .putString("keyset", "00ff00ff")
            .commit()
        works(StorageEncryption.open(context))
    }
}
