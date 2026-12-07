package de.rimuru.avertly.data.alarms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.google.crypto.tink.Aead
import de.rimuru.avertly.di.AlarmStore
import de.rimuru.avertly.domain.alarm.AlarmEntry
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The active alarms, saved encrypted so they survive the app process being killed. A store that
 * cannot be read is dropped; the next sync refills it.
 */
@Singleton
class ActiveAlarms @Inject constructor(@AlarmStore store: DataStore<Preferences>, aead: Aead) :
    EncryptedList<AlarmEntry>(store, aead, "active_alarms", AlarmEntry.serializer()) {

    fun get(alarmId: String): AlarmEntry? = entries.value.find { it.alarmId == alarmId }

    /** Changes one alarm, if it is still active. */
    suspend fun change(alarmId: String, transform: (AlarmEntry) -> AlarmEntry) = update { list ->
        list.map { if (it.alarmId == alarmId) transform(it) else it }
    }
}
