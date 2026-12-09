package de.rimuru.avertly.data.keys

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.di.KeyStore
import de.rimuru.avertly.domain.push.Clock
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Known keys by kid. */
/** What may be shown of the current key: its ID and since when it is stored, in Unix seconds. */
data class KeyInfo(val kid: String, val since: Long?)

fun interface KeyRing {
    suspend fun keys(): Map<String, ByteArray>
}

/**
 * Stores the installation key encrypted with Tink, whose keyset is protected by the Android
 * Keystore. After a rotation the old key stays until HA confirmed the switch, since HA encrypts
 * with it until then, and [RETIRED_FOR] seconds longer for pushes sent just before
 * (docs/technical/protocol.md#keys).
 */
@Singleton
class KeyStorage
@Inject
constructor(
    @param:KeyStore private val store: DataStore<Preferences>,
    private val aead: Aead,
    private val clock: Clock,
) : KeyRing {
    /**
     * The current key's ID and when it was stored, following every change; for the debug screen.
     */
    val info: Flow<KeyInfo?> =
        store.data.map { prefs ->
            prefs[SEALED_KEY]?.let(::unseal)?.let { KeyInfo(it.kid, prefs[KEY_SINCE]) }
        }

    suspend fun save(key: InstallationKey) {
        store.edit {
            it[SEALED_KEY] = seal(key)
            it[KEY_SINCE] = clock.now()
        }
    }

    /** [key] becomes current; the one before keeps decrypting until [confirmed]. */
    suspend fun rotate(key: InstallationKey) {
        store.edit {
            val old = it[SEALED_KEY]?.let(::unseal)
            if (old?.kid == key.kid) return@edit
            it[SEALED_KEY] = seal(key)
            it[KEY_SINCE] = clock.now()
            if (old == null) return@edit
            // A key HA never switched to is just replaced: HA still uses the retired one
            if (it[RETIRED_UNTIL] != UNCONFIRMED) it[SEALED_RETIRED] = seal(old)
            it[RETIRED_UNTIL] = UNCONFIRMED
        }
    }

    /** HA uses the current key now; the retired one stays a little longer for late pushes. */
    suspend fun confirmed() {
        store.edit {
            if (it[RETIRED_UNTIL] == UNCONFIRMED) it[RETIRED_UNTIL] = clock.now() + RETIRED_FOR
        }
    }

    /** Only the current key's ID, e.g. for the debug screen. */
    suspend fun kid(): String? = current()?.kid

    suspend fun clear() {
        store.edit {
            it.remove(SEALED_KEY)
            it.remove(SEALED_RETIRED)
            it.remove(RETIRED_UNTIL)
            it.remove(KEY_SINCE)
        }
    }

    override suspend fun keys(): Map<String, ByteArray> {
        val prefs = store.data.first()
        val current = prefs[SEALED_KEY]?.let(::unseal) ?: return emptyMap()
        val retired =
            prefs[SEALED_RETIRED]
                ?.takeIf { (prefs[RETIRED_UNTIL] ?: 0) > clock.now() }
                ?.let(::unseal)
        return listOfNotNull(retired, current).associate { it.kid to it.secret }
    }

    private suspend fun current(): InstallationKey? = store.data.first()[SEALED_KEY]?.let(::unseal)

    private fun seal(key: InstallationKey): String {
        val plain = "${key.kid}.${Base64Url.encode(key.secret)}".encodeToByteArray()
        return Base64Url.encode(aead.encrypt(plain, ASSOCIATED_DATA))
    }

    /**
     * Null if the Keystore can no longer open it, e.g. after some system updates: the key counts as
     * missing, and the next key check stores HA's again instead of failing every push for good.
     */
    private fun unseal(sealed: String): InstallationKey? =
        try {
            val (kid, secret) =
                aead.decrypt(Base64Url.decode(sealed), ASSOCIATED_DATA).decodeToString().split('.')
            InstallationKey(kid, Base64Url.decode(secret))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private companion object {
        val SEALED_KEY = stringPreferencesKey("installation_key")
        val SEALED_RETIRED = stringPreferencesKey("retired_key")
        val RETIRED_UNTIL = longPreferencesKey("retired_until")
        val KEY_SINCE = longPreferencesKey("key_since")
        val ASSOCIATED_DATA = "avertly installation key".encodeToByteArray()

        /** Like PushHandler.MAX_AGE: older alarms do not ring anyway. */
        const val RETIRED_FOR = 60 * 60L

        /** Kept until HA confirmed the switch. */
        const val UNCONFIRMED = Long.MAX_VALUE
    }
}
