package de.rimuru.avertly.data.api

import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmList
import de.rimuru.avertly.data.protocol.ApiError
import de.rimuru.avertly.data.protocol.CrashReport
import de.rimuru.avertly.data.protocol.EndRequest
import de.rimuru.avertly.data.protocol.Installation
import de.rimuru.avertly.data.protocol.InstallationKey
import de.rimuru.avertly.data.protocol.InstallationRegistration
import de.rimuru.avertly.data.protocol.KeyConfirmation
import de.rimuru.avertly.data.protocol.KeyState
import de.rimuru.avertly.data.protocol.PairingConfirmation
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.Report
import de.rimuru.avertly.data.protocol.SelfTestReport
import de.rimuru.avertly.data.protocol.SoundList
import de.rimuru.avertly.data.protocol.StatusReport
import de.rimuru.avertly.data.protocol.TestAlarmRequest
import de.rimuru.avertly.data.protocol.TestAlarmSent
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.data.server.notReached
import java.io.IOException
import javax.inject.Inject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.HttpException
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url

/** The integration's API, written after spec/openapi.yaml. */
interface AvertlyApi {
    @POST("installations") suspend fun register(@Body body: InstallationRegistration): Installation

    @GET("installations/{id}") suspend fun installation(@Path("id") id: String): Installation

    /** Removes the installation in HA, which then sends this device no more alarms. */
    @DELETE("installations/{id}") suspend fun deleteInstallation(@Path("id") id: String)

    /** Whether this device needs a new key; never key material. */
    @GET("installations/{id}/key") suspend fun keyState(@Path("id") id: String): KeyState

    /** A new pending key, handed out this once. */
    @POST("installations/{id}/key") suspend fun newKey(@Path("id") id: String): InstallationKey

    @POST("installations/{id}/key/confirm")
    suspend fun confirmKey(@Path("id") id: String, @Body body: KeyConfirmation)

    @POST("installations/{id}/pairing") suspend fun requestPairing(@Path("id") id: String)

    @POST("installations/{id}/pairing/confirm")
    suspend fun confirmPairing(
        @Path("id") id: String,
        @Body body: PairingConfirmation,
    ): Installation

    @GET("alarms")
    suspend fun alarms(
        @Query("installation_id") installationId: String,
        @Query("active") active: Boolean,
    ): AlarmList

    @GET("alarms/{id}")
    suspend fun alarm(
        @Path("id") id: String,
        @Query("installation_id") installationId: String,
    ): Alarm

    @POST("alarms/{id}/status")
    suspend fun reportStatus(@Path("id") id: String, @Body body: StatusReport)

    @POST("alarms/{id}/end") suspend fun end(@Path("id") id: String, @Body body: EndRequest)

    @POST("installations/{id}/test")
    suspend fun testAlarm(@Path("id") id: String, @Body body: TestAlarmRequest): TestAlarmSent

    @POST("installations/{id}/self-test")
    suspend fun reportSelfTest(@Path("id") id: String, @Body body: SelfTestReport): Versions

    @GET("installations/{id}/report") suspend fun report(@Path("id") id: String): Report

    @POST("installations/{id}/crash")
    suspend fun reportCrash(@Path("id") id: String, @Body body: CrashReport)

    @GET("sounds") suspend fun sounds(@Query("installation_id") installationId: String): SoundList

    /** Read as a stream, so a file larger than announced is cut off instead of loaded. */
    @Streaming
    @GET("sounds/{id}")
    suspend fun sound(
        @Path("id") id: String,
        @Query("installation_id") installationId: String,
    ): okhttp3.ResponseBody

    /** A file from HA itself, e.g. the profile picture; [path] is checked by [isHaPath]. */
    @GET suspend fun download(@Url path: String): okhttp3.ResponseBody

    /** HA's own configuration endpoint, for its internal and external URL. */
    @GET("/api/config") suspend fun haConfig(): HaConfig

    companion object {
        /** Replaced per request by the current address. */
        const val PLACEHOLDER_BASE = "https://avertly.invalid/api/avertly/"
    }
}

@kotlinx.serialization.Serializable
data class HaConfig(
    @kotlinx.serialization.SerialName("internal_url") val internalUrl: String? = null,
    @kotlinx.serialization.SerialName("external_url") val externalUrl: String? = null,
    @kotlinx.serialization.SerialName("location_name") val locationName: String? = null,
)

/**
 * Sends each request to the address that fits right now (home network or away), and to the next one
 * if it cannot be reached (docs/technical/system/login.md#login).
 */
class CurrentAddressInterceptor @Inject constructor(private val addresses: AddressSource) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val candidates = blockingInInterceptor { addresses.candidates() }
        for ((index, address) in candidates.withIndex()) {
            val base = address.base.toHttpUrl()
            val url = request.url.newBuilder().scheme(base.scheme).host(base.host).port(base.port)
            try {
                return chain.proceed(request.newBuilder().url(url.build()).build()).also {
                    addresses.answered(address, candidates.take(index))
                }
            } catch (e: IOException) {
                // What may have reached HA is not sent twice; a GET changes nothing
                val retry = notReached(e) || request.method == "GET"
                if (index == candidates.lastIndex || !retry) throw e
            }
        }
        error("unreachable")
    }
}

/** Adds the access token; after a 401 it refreshes once and retries. */
class AuthInterceptor @Inject constructor(private val session: Session) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val first = chain.proceed(authorized(chain))
        if (first.code != 401) return first
        first.close()
        blockingInInterceptor { session.invalidateAccessToken() }
        return chain.proceed(authorized(chain))
    }

    private fun authorized(chain: Interceptor.Chain) =
        chain
            .request()
            .newBuilder()
            .header("Authorization", "Bearer ${blockingInInterceptor { session.accessToken() }}")
            .build()
}

/** Only paths on HA itself get the token: no scheme, host or parent references. */
fun isHaPath(path: String) =
    Regex("^/api/[A-Za-z0-9_./-]+$").matches(path) && ".." !in path && "//" !in path

/** The shared error body of an HTTP error, if it has one. */
fun HttpException.apiError(): ApiError? = runCatching {
    ProtocolJson.decodeFromString(ApiError.serializer(), response()?.errorBody()?.string()!!)
}
    .getOrNull()
