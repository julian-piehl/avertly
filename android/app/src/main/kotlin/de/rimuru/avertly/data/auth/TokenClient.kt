package de.rimuru.avertly.data.auth

import de.rimuru.avertly.data.api.UnreadableAnswer
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("refresh_token") val refreshToken: String? = null,
) {
    override fun toString() = "TokenResponse(expiresIn=$expiresIn, <redacted>)"
}

/** HA rejected the refresh token or code: signing in again is the only way out. */
class InvalidGrantException : IOException("invalid_grant")

/** HA's OAuth endpoints `/auth/token` and `/auth/revoke`, form encoded as OAuth requires. */
class TokenClient @Inject constructor(@param:PlainHttp private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exchange(login: PendingLogin, code: String): TokenResponse =
        post(
            login.target.base,
            "token",
            "grant_type" to "authorization_code",
            "code" to code,
            "client_id" to login.target.clientId,
            "code_verifier" to login.verifier,
        )

    suspend fun refresh(base: String, clientId: String, refreshToken: String): TokenResponse =
        post(
            base,
            "token",
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to clientId,
        )

    /** HA answers 200 whether or not the token existed. */
    suspend fun revoke(base: String, refreshToken: String) {
        call(base, "revoke", "token" to refreshToken).close()
    }

    private suspend fun post(base: String, path: String, vararg fields: Pair<String, String>) =
        call(base, path, *fields).use { response ->
            val body = response.body.string()
            when {
                response.isSuccessful ->
                    try {
                        json.decodeFromString(TokenResponse.serializer(), body)
                    } catch (_: IllegalArgumentException) {
                        throw UnreadableAnswer()
                    }
                response.code == 400 && "invalid_grant" in body -> throw InvalidGrantException()
                // The body may echo request data; only the status is reported
                else -> throw IOException("token endpoint answered ${response.code}")
            }
        }

    private suspend fun call(base: String, path: String, vararg fields: Pair<String, String>) =
        withContext(Dispatchers.IO) {
            val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
            http.newCall(Request.Builder().url("$base/auth/$path").post(form).build()).execute()
        }
}

/** The OkHttp client without an access token. */
@javax.inject.Qualifier @Retention(AnnotationRetention.BINARY) annotation class PlainHttp
