package de.rimuru.avertly.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.google.crypto.tink.Aead
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.alarms.AlarmSync
import de.rimuru.avertly.data.crypto.StorageEncryption
import de.rimuru.avertly.data.keys.KeyRing
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.data.server.AddressResolver
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.data.state.PushStateStore
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.push.PushState
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class KeyStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class PushStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AuthStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ServerStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class InstallationStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class AlarmStore

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    @KeyStore
    fun keyStore(@ApplicationContext context: Context) = store(context, "keys")

    @Provides
    @Singleton
    @PushStore
    fun pushStore(@ApplicationContext context: Context) = store(context, "push_state")

    @Provides
    @Singleton
    @AuthStore
    fun authStore(@ApplicationContext context: Context) = store(context, "auth")

    @Provides
    @Singleton
    @ServerStore
    fun serverStore(@ApplicationContext context: Context) = store(context, "server")

    @Provides
    @Singleton
    @InstallationStore
    fun installationStore(@ApplicationContext context: Context) = store(context, "installation")

    @Provides
    @Singleton
    @AlarmStore
    fun alarmStore(@ApplicationContext context: Context) = store(context, "alarms")

    private fun store(context: Context, name: String): DataStore<Preferences> = preferencesStore {
        context.preferencesDataStoreFile(name)
    }

    @Provides
    @Singleton
    fun storageEncryption(@ApplicationContext context: Context) = StorageEncryption.open(context)

    @Provides fun aead(encryption: StorageEncryption): Aead = encryption.aead

    @Provides fun clock(): Clock = Clock { System.currentTimeMillis() / 1000 }

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default + LogFailures)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun keyRing(storage: KeyStorage): KeyRing

    @Binds abstract fun pushState(store: PushStateStore): PushState

    @Binds abstract fun addressSource(resolver: AddressResolver): AddressSource

    @Binds abstract fun alarmSync(controller: AlarmController): AlarmSync
}

/**
 * A background task that fails must not take the process down, and with it an alarm that rings.
 * Only the type is logged: messages may quote alarm contents.
 */
val LogFailures = CoroutineExceptionHandler { _, e ->
    AppLog.e(
        "ApplicationScope",
        "Background task failed: ${e::class.qualifiedName} at ${e.stackTrace.firstOrNull()}",
    )
}
