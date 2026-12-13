package de.rimuru.avertly.testing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.google.crypto.tink.Aead
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import de.rimuru.avertly.data.crypto.StorageEncryption
import de.rimuru.avertly.di.AlarmStore
import de.rimuru.avertly.di.AppModule
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.di.AuthStore
import de.rimuru.avertly.di.InstallationStore
import de.rimuru.avertly.di.KeyStore
import de.rimuru.avertly.di.PushStore
import de.rimuru.avertly.di.ServerStore
import de.rimuru.avertly.di.preferencesStore
import de.rimuru.avertly.domain.push.Clock
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher

/**
 * Replaces what tests cannot use: the Android Keystore (missing on the JVM), the real clock, the
 * process-wide stores, and the coroutine scope, which runs on the test's dispatcher instead.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AppModule::class])
object TestAppModule {
    @Provides @Singleton fun dispatcher(): TestDispatcher = StandardTestDispatcher()

    @Provides
    @Singleton
    @ApplicationScope
    fun scope(dispatcher: TestDispatcher): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatcher)

    @Provides @Singleton fun clock(clock: TestClock): Clock = clock

    @Provides @Singleton fun aead(): Aead = TestAead()

    @Provides
    @Singleton
    fun storageEncryption(aead: Aead) = StorageEncryption(aead, keystore = true)

    @Provides
    @Singleton
    @KeyStore
    fun keyStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "keys")

    @Provides
    @Singleton
    @PushStore
    fun pushStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "push_state")

    @Provides
    @Singleton
    @AuthStore
    fun authStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "auth")

    @Provides
    @Singleton
    @ServerStore
    fun serverStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "server")

    @Provides
    @Singleton
    @InstallationStore
    fun installationStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "installation")

    @Provides
    @Singleton
    @AlarmStore
    fun alarmStore(@ApplicationContext context: Context, dispatcher: TestDispatcher) =
        store(context, dispatcher, "alarms")

    /** A new file per test: the app's stores are process-wide and would outlive one. */
    private fun store(
        context: Context,
        dispatcher: TestDispatcher,
        name: String,
    ): DataStore<Preferences> =
        preferencesStore(CoroutineScope(SupervisorJob() + dispatcher)) {
            File(context.filesDir, "datastore/$name.preferences_pb")
        }
}
