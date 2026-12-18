package de.rimuru.avertly.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.data.api.AuthInterceptor
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.api.CurrentAddressInterceptor
import de.rimuru.avertly.data.api.ReadableAnswers
import de.rimuru.avertly.data.auth.PlainHttp
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.report.ReportInterceptor
import de.rimuru.avertly.data.server.HttpPolicyInterceptor
import de.rimuru.avertly.devtools.DevTools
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
    fun plainHttp(
        httpPolicy: HttpPolicyInterceptor,
        report: ReportInterceptor,
        devTools: DevTools,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .followRedirects(false)
            .connectTimeout(Duration.ofSeconds(10))
            .callTimeout(Duration.ofSeconds(30))
            // First, also in the API client built from this one: it sees each call as a whole
            .addInterceptor(report)
            .addNetworkInterceptor(httpPolicy)
            .apply { if (BuildConfig.DEV_APP) devTools.plainInterceptors.forEach(::addInterceptor) }
            .build()

    @Provides
    @Singleton
    fun api(
        @PlainHttp plain: OkHttpClient,
        address: CurrentAddressInterceptor,
        auth: AuthInterceptor,
        devTools: DevTools,
    ): AvertlyApi =
        Retrofit.Builder()
            .baseUrl(AvertlyApi.PLACEHOLDER_BASE)
            .client(
                plain
                    .newBuilder()
                    .apply {
                        if (BuildConfig.DEV_APP) {
                            devTools.firstApiInterceptors.forEach(::addInterceptor)
                        }
                    }
                    .addInterceptor(address)
                    .addInterceptor(auth)
                    .apply {
                        if (BuildConfig.DEV_APP) {
                            devTools.lastApiInterceptors.forEach(::addInterceptor)
                        }
                    }
                    .build()
            )
            .addConverterFactory(converter)
            .build()
            .create(AvertlyApi::class.java)
}
