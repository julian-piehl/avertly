package de.rimuru.avertly.data.state

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import de.rimuru.avertly.di.PushStore
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.domain.push.PushState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Persists seen message IDs and ended alarm IDs as `id@seconds`, pruned after [RETENTION] seconds.
 */
@Singleton
class PushStateStore
@Inject
constructor(@param:PushStore private val store: DataStore<Preferences>) : PushState {

    override suspend fun markSeen(id: String, now: Long): Boolean {
        var fresh = false
        store.edit { prefs ->
            val seen = prune(prefs[SEEN].orEmpty(), now)
            fresh = seen.none { it.substringBefore('@') == id }
            prefs[SEEN] = if (fresh) seen + "$id@$now" else seen
        }
        return fresh
    }

    override suspend fun isEnded(alarmId: String, now: Long): Boolean =
        prune(store.data.first()[ENDED].orEmpty(), now).any { it.substringBefore('@') == alarmId }

    override suspend fun markEnded(alarmId: String, now: Long) {
        store.edit { prefs -> prefs[ENDED] = prune(prefs[ENDED].orEmpty(), now) + "$alarmId@$now" }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun prune(entries: Set<String>, now: Long) =
        entries.filterTo(mutableSetOf()) {
            now - (it.substringAfter('@').toLongOrNull() ?: 0) < RETENTION
        }

    private companion object {
        /** Every message young enough to be accepted is remembered, whatever the clocks say. */
        const val RETENTION = PushHandler.MAX_MESSAGE_AGE + 2 * PushHandler.MAX_CLOCK_SKEW
        val SEEN = stringSetPreferencesKey("seen_message_ids")
        val ENDED = stringSetPreferencesKey("ended_alarm_ids")
    }
}
