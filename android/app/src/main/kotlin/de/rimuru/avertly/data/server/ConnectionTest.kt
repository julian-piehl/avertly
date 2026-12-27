package de.rimuru.avertly.data.server

import de.rimuru.avertly.data.api.readAtMost
import de.rimuru.avertly.data.auth.PlainHttp
import de.rimuru.avertly.data.report.AppLog
import java.io.IOException
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

// The request carries no credentials, so the error is safe to log
private fun log(e: Exception) =
    AppLog.i("ConnectionTest", "Connection test failed: ${e::class.simpleName}")

enum class ConnectionResult {
    OK,
    /** Home Assistant answers, but Avertly is not installed. */
    NO_INTEGRATION,
    UNREACHABLE,
    CERTIFICATE,
}

/**
 * Fetches the integration's public client page. It carries no credentials, so it may go to an
 * address not confirmed yet (docs/technical/security.md#transport).
 */
class ConnectionTest @Inject constructor(@PlainHttp plain: OkHttpClient) {
    private val http = plain.newBuilder().apply { networkInterceptors().clear() }.build()

    suspend fun check(base: String): ConnectionResult =
        withContext(Dispatchers.IO) {
            try {
                http
                    .newCall(Request.Builder().url("$base/api/avertly/client").build())
                    .execute()
                    .use {
                        // Anything may answer at a typed address; the client page is tiny
                        if (
                            it.code == 200 &&
                                "redirect_uri" in
                                    it.body.byteStream().readAtMost(MAX_PAGE).decodeToString()
                        )
                            ConnectionResult.OK
                        else ConnectionResult.NO_INTEGRATION
                    }
            } catch (e: SSLException) {
                log(e)
                ConnectionResult.CERTIFICATE
            } catch (e: IOException) {
                log(e)
                ConnectionResult.UNREACHABLE
            } catch (e: IllegalArgumentException) {
                log(e)
                ConnectionResult.UNREACHABLE
            }
        }

    private companion object {
        const val MAX_PAGE = 16 * 1024
    }
}
