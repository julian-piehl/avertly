package de.rimuru.avertly.data.keys

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.di.KeyStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Known keys by kid. */
fun interface KeyRing {
    suspend fun keys(): Map<String, ByteArray>
}

/**
 * Stores the installation key encrypted with Tink, whose keyset is protected by the Android
 * Keystore.
 */
@Singleton
class KeyStorage
@Inject
constructor(@param:KeyStore private val store: DataStore<Preferences>, private val aead: Aead) :
    KeyRing {
    val hasKey: Flow<Boolean> = store.data.map { it[SEALED_KEY] != null }

    suspend fun save(key: InstallationKey) {
        val plain = "${key.kid}.${Base64Url.encode(key.secret)}".encodeToByteArray()
        store.edit { it[SEALED_KEY] = Base64Url.encode(aead.encrypt(plain, ASSOCIATED_DATA)) }
    }

    /** Only the key ID, e.g. for the debug screen. */
    suspend fun kid(): String? = keys().keys.firstOrNull()

    suspend fun clear() {
        store.edit { it.remove(SEALED_KEY) }
    }

    override suspend fun keys(): Map<String, ByteArray> {
        val sealed = store.data.first()[SEALED_KEY] ?: return emptyMap()
        val (kid, secret) =
            aead.decrypt(Base64Url.decode(sealed), ASSOCIATED_DATA).decodeToString().split('.')
        return mapOf(kid to Base64Url.decode(secret))
    }

    private companion object {
        val SEALED_KEY = stringPreferencesKey("installation_key")
        val ASSOCIATED_DATA = "avertly installation key".encodeToByteArray()
    }
}
