package de.rimuru.avertly.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.data.keys.KeyRing
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.state.PushStateStore
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.push.PushState
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class KeyStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class PushStore

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class ApplicationScope

private val Context.keyStore by preferencesDataStore("keys")
private val Context.pushStore by preferencesDataStore("push_state")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    @KeyStore
    fun keyStore(@ApplicationContext context: Context): DataStore<Preferences> = context.keyStore

    @Provides
    @Singleton
    @PushStore
    fun pushStore(@ApplicationContext context: Context): DataStore<Preferences> = context.pushStore

    @Provides
    @Singleton
    fun aead(@ApplicationContext context: Context): Aead {
        AeadConfig.register()
        return AndroidKeysetManager.Builder()
            .withSharedPref(context, "keyset", "avertly_keyset")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://avertly_master_key")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Provides fun clock(): Clock = Clock { System.currentTimeMillis() / 1000 }

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun keyRing(storage: KeyStorage): KeyRing

    @Binds abstract fun pushState(store: PushStateStore): PushState
}
