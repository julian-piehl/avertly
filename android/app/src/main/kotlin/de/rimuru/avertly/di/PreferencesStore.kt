package de.rimuru.avertly.di

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import de.rimuru.avertly.data.report.AppLog
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * A preferences store of the app. A damaged file starts empty instead of failing every read, which
 * would stop alarms for good: HA hands out the key, the alarms and the login again.
 */
fun preferencesStore(
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    file: () -> File,
): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler =
            ReplaceFileCorruptionHandler {
                AppLog.w("PreferencesStore", "Damaged store replaced by an empty one")
                emptyPreferences()
            },
        scope = scope,
        produceFile = file,
    )
