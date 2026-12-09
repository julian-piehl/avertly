package de.rimuru.avertly.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.data.api.AuthInterceptor
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.api.CurrentAddressInterceptor
import de.rimuru.avertly.data.api.ReadableAnswers
import de.rimuru.avertly.data.auth.PlainHttp
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.server.HttpPolicyInterceptor
import java.time.Duration
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    val converter =
        ReadableAnswers(ProtocolJson.asConverterFactory("application/json".toMediaType()))

    /** Without a token: login, token refresh, connection test. Redirects are not followed. */
    @Provides
    @Singleton
    @PlainHttp
    fun plainHttp(httpPolicy: HttpPolicyInterceptor): OkHttpClient =
        OkHttpClient.Builder()
            .followRedirects(false)
            .connectTimeout(Duration.ofSeconds(10))
            .callTimeout(Duration.ofSeconds(30))
            .addNetworkInterceptor(httpPolicy)
            .build()

    @Provides
    @Singleton
    fun api(
        @PlainHttp plain: OkHttpClient,
        address: CurrentAddressInterceptor,
        auth: AuthInterceptor,
    ): AvertlyApi =
        Retrofit.Builder()
            .baseUrl(AvertlyApi.PLACEHOLDER_BASE)
            .client(plain.newBuilder().addInterceptor(address).addInterceptor(auth).build())
            .addConverterFactory(converter)
            .build()
            .create(AvertlyApi::class.java)
}
