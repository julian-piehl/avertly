package de.rimuru.avertly.data.alarms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.di.AlarmStore
import de.rimuru.avertly.domain.alarm.AlarmEntry
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

/**
 * The active alarms, kept in memory and saved encrypted, so they survive the app process being
 * killed. Decrypted contents never leave the app's memory (docs/technical/security.md).
 */
@Singleton
class ActiveAlarms
@Inject
constructor(@param:AlarmStore private val store: DataStore<Preferences>, private val aead: Aead) {
    private val state = MutableStateFlow<List<AlarmEntry>>(emptyList())
    private val mutex = Mutex()
    private var loaded = false

    /** Empty until [load] or the first change; collectors see every change. */
    val entries: StateFlow<List<AlarmEntry>> = state

    suspend fun load(): List<AlarmEntry> = mutex.withLock { ensureLoaded() }

    fun get(alarmId: String): AlarmEntry? = state.value.find { it.alarmId == alarmId }

    /** Applies [transform] to the current list and saves the result. */
    suspend fun update(transform: (List<AlarmEntry>) -> List<AlarmEntry>): List<AlarmEntry> =
        mutex.withLock {
            val updated = transform(ensureLoaded())
            if (updated != state.value) {
                state.value = updated
                store.edit { it[ALARMS] = encrypt(updated) }
            }
            updated
        }

    /** Changes one alarm, if it is still active. */
    suspend fun change(alarmId: String, transform: (AlarmEntry) -> AlarmEntry) = update { list ->
        list.map { if (it.alarmId == alarmId) transform(it) else it }
    }

    private suspend fun ensureLoaded(): List<AlarmEntry> {
        if (!loaded) {
            state.value = store.data.first()[ALARMS]?.let(::decrypt).orEmpty()
            loaded = true
        }
        return state.value
    }

    private fun encrypt(entries: List<AlarmEntry>): String =
        Base64Url.encode(
            aead.encrypt(ProtocolJson.encodeToString(SERIALIZER, entries).encodeToByteArray(), AD)
        )

    /** A store that cannot be read (new key, old format) is dropped; the next sync refills it. */
    private fun decrypt(value: String): List<AlarmEntry>? =
        try {
            ProtocolJson.decodeFromString(
                SERIALIZER,
                aead.decrypt(Base64Url.decode(value), AD).decodeToString(),
            )
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private companion object {
        val ALARMS = stringPreferencesKey("alarms")
        val SERIALIZER = ListSerializer(AlarmEntry.serializer())
        val AD = "active_alarms".encodeToByteArray()
    }
}
