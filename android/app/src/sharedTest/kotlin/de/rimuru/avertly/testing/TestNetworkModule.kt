package de.rimuru.avertly.testing

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.auth.PlainHttp
import de.rimuru.avertly.di.NetworkModule
import javax.inject.Singleton
import okhttp3.OkHttpClient

/** HA is [FakeHa]; nothing goes over the network. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [NetworkModule::class])
abstract class TestNetworkModule {
    @Binds abstract fun api(ha: FakeHa): AvertlyApi

    companion object {
        @Provides @Singleton @PlainHttp fun plainHttp(): OkHttpClient = OkHttpClient()
    }
}
