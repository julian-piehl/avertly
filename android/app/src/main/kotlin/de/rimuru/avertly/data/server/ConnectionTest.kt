package de.rimuru.avertly.data.server

import android.util.Log
import de.rimuru.avertly.data.api.readAtMost
import de.rimuru.avertly.data.auth.PlainHttp
import java.io.IOException
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

// The request carries no credentials, so the error is safe to log
private fun log(e: Exception) = Log.i("ConnectionTest", "Connection test failed: $e")

enum class ConnectionResult {
    OK,
    /** Home Assistant answers, but Avertly is not installed. */
    NO_INTEGRATION,
    UNREACHABLE,
    CERTIFICATE,
}

/**
 * Fetches the integration's public client page: in setup, the only request allowed before the home
 * network is known, and before an address entered in the settings is saved. It carries no
 * credentials (docs/technical/security.md#transport).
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
                        // The page is tiny; whatever answers at an address the user typed may not
                        // be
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
