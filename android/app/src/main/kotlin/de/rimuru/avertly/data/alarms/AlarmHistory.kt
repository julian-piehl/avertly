package de.rimuru.avertly.data.alarms

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.google.crypto.tink.Aead
import de.rimuru.avertly.di.AlarmStore
import de.rimuru.avertly.domain.alarm.HistoryEntry
import javax.inject.Inject
import javax.inject.Singleton

/** Ended alarms, saved encrypted for 7 days; see HistoryPolicy. */
@Singleton
class AlarmHistory @Inject constructor(@AlarmStore store: DataStore<Preferences>, aead: Aead) :
    EncryptedList<HistoryEntry>(store, aead, "alarm_history", HistoryEntry.serializer())
