package de.rimuru.avertly.data.state

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import de.rimuru.avertly.di.PushStore
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.domain.push.PushState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Persists seen message IDs and ended alarm IDs as `id@seconds`, pruned after [RETENTION] seconds,
 * and shown info alarms while they are active.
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

    override suspend fun markShown(alarmId: String): Boolean {
        var fresh = false
        store.edit { prefs ->
            val shown = prefs[SHOWN].orEmpty()
            fresh = alarmId !in shown
            if (fresh) prefs[SHOWN] = shown + alarmId
        }
        return fresh
    }

    override suspend fun keepShown(active: Set<String>) {
        store.edit { prefs -> prefs[SHOWN] = prefs[SHOWN].orEmpty() intersect active }
    }

    /**
     * Whether an envelope with an unknown key may start a key check: at most one per
     * [KEY_CHECK_COOLDOWN], since any app on the device can send such envelopes. Real key rotations
     * are announced by a push that decrypts and are not limited.
     */
    suspend fun allowKeyCheck(now: Long): Boolean {
        var allowed = false
        store.edit { prefs ->
            val last = prefs[LAST_KEY_CHECK]
            // A clock set back counts as time passed, else checks would stop until it caught up
            allowed = last == null || now - last !in 0 until KEY_CHECK_COOLDOWN
            if (allowed) prefs[LAST_KEY_CHECK] = now
        }
        return allowed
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
        const val KEY_CHECK_COOLDOWN = 15 * 60L
        val SEEN = stringSetPreferencesKey("seen_message_ids")
        val LAST_KEY_CHECK = longPreferencesKey("last_unknown_key_check")
        val ENDED = stringSetPreferencesKey("ended_alarm_ids")
        val SHOWN = stringSetPreferencesKey("shown_info_alarm_ids")
    }
}
