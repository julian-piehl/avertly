package de.rimuru.avertly.data.alarms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.report.AppLog
import java.security.GeneralSecurityException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/**
 * A list kept in memory and saved encrypted with Tink under [name]; decrypted contents never leave
 * the app's memory (docs/technical/security.md).
 */
abstract class EncryptedList<T>(
    private val store: DataStore<Preferences>,
    private val aead: Aead,
    name: String,
    serializer: KSerializer<T>,
) {
    private val key = stringPreferencesKey(name)
    private val associatedData = name.encodeToByteArray()
    private val listSerializer = ListSerializer(serializer)
    private val state = MutableStateFlow<List<T>>(emptyList())
    private val mutex = Mutex()
    private var loaded = false

    /** Empty until [load] or the first change; collectors see every change. */
    val entries: StateFlow<List<T>> = state

    suspend fun load(): List<T> = mutex.withLock { ensureLoaded() }

    /**
     * Applies [transform] to the current list and saves the result. A failed save keeps the change
     * in memory: an alarm still rings, and after a restart the sync with HA fills the gap.
     */
    suspend fun update(transform: (List<T>) -> List<T>): List<T> = mutex.withLock {
        val updated = transform(ensureLoaded())
        if (updated != state.value) {
            state.value = updated
            try {
                store.edit { it[key] = encrypt(updated) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Also the Keystore's own errors, which are not all GeneralSecurityExceptions
                AppLog.w(TAG, "Not saved: ${e::class.simpleName}")
            }
        }
        updated
    }

    private suspend fun ensureLoaded(): List<T> {
        if (!loaded) {
            state.value = store.data.first()[key]?.let(::decrypt).orEmpty()
            loaded = true
        }
        return state.value
    }

    private fun encrypt(entries: List<T>): String =
        Base64Url.encode(
            aead.encrypt(
                ProtocolJson.encodeToString(listSerializer, entries).encodeToByteArray(),
                associatedData,
            )
        )

    /** A list that cannot be read (new key, old format) is dropped. */
    private fun decrypt(value: String): List<T>? =
        try {
            ProtocolJson.decodeFromString(
                listSerializer,
                aead.decrypt(Base64Url.decode(value), associatedData).decodeToString(),
            )
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}

private const val TAG = "EncryptedList"
