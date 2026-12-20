package de.rimuru.avertly.data.installation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.di.InstallationStore
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.versions.Compatibility
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * What HA last said about its version, and the notifications that follow from it: an available
 * update once per version, an incompatibility every day until solved. See
 * docs/technical/development/releases.md.
 */
@Singleton
class VersionCheck
@Inject
constructor(
    @param:InstallationStore private val store: DataStore<Preferences>,
    private val notifications: AlarmNotifications,
    private val clock: Clock,
) {
    val compatibility: Flow<Compatibility> = store.data.map(::compatibility)

    /** HA's version while it is newer than this app and its card was not closed. */
    val update: Flow<String?> =
        store.data.map { prefs ->
            prefs[INTEGRATION]?.takeIf {
                compatibility(prefs) == Compatibility.UPDATE_AVAILABLE && prefs[CLOSED] != it
            }
        }

    suspend fun current(): Compatibility = compatibility.first()

    /** HA's integration version as last heard, for the bug report. */
    suspend fun integrationVersion(): String? = store.data.first()[INTEGRATION]

    /** HA's own version as last heard, for the bug report; unknown from integrations before it. */
    suspend fun haVersion(): String? = store.data.first()[HA]

    /** HA's answer: remembered, and notified as far as it is news. */
    suspend fun learned(versions: Versions) {
        val prefs = store.edit {
            it[INTEGRATION] = versions.integrationVersion
            it[MIN_APP] = versions.minAppVersion
            versions.haVersion?.let { v -> it[HA] = v } ?: it.remove(HA)
        }
        notify(prefs)
    }

    /** Closes the update card until the next version. */
    suspend fun closeUpdate() {
        store.edit { prefs -> prefs[INTEGRATION]?.let { prefs[CLOSED] = it } }
    }

    private suspend fun notify(prefs: Preferences) {
        val state = compatibility(prefs)
        val version = prefs[INTEGRATION]
        if (state.incompatible) {
            val last = prefs[INCOMPATIBLE_NOTIFIED]
            // A little early is still daily: the daily self-test does not run to the minute
            if (last == null || clock.now() - last >= DAY_SECONDS - SLACK_SECONDS) {
                notifications.incompatible(state, version)
                store.edit { it[INCOMPATIBLE_NOTIFIED] = clock.now() }
            }
        } else {
            notifications.incompatible(null, null)
            store.edit { it.remove(INCOMPATIBLE_NOTIFIED) }
        }
        if (state == Compatibility.UPDATE_AVAILABLE && version != null) {
            if (prefs[UPDATE_NOTIFIED] != version) {
                notifications.update(version)
                store.edit { it[UPDATE_NOTIFIED] = version }
            }
        } else {
            notifications.update(null)
        }
    }

    private fun compatibility(prefs: Preferences) =
        Compatibility.of(ThisDevice.appVersion, prefs[INTEGRATION], prefs[MIN_APP])

    private companion object {
        val INTEGRATION = stringPreferencesKey("integration_version")
        val MIN_APP = stringPreferencesKey("min_app_version")
        val HA = stringPreferencesKey("ha_version")
        val UPDATE_NOTIFIED = stringPreferencesKey("update_notified")
        val CLOSED = stringPreferencesKey("update_closed")
        val INCOMPATIBLE_NOTIFIED = longPreferencesKey("incompatible_notified")
        const val DAY_SECONDS = 24 * 3600L
        const val SLACK_SECONDS = 3600L
    }
}
