package de.rimuru.avertly.data.report

import android.os.SystemClock
import de.rimuru.avertly.data.api.AvertlyApi
import java.io.IOException
import javax.inject.Inject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Notes every call to HA in the history: method, path, status or error type, and duration. Never
 * the host, the query or a body. Outermost, so it also sees a call that fails before it is sent (no
 * address, the token refresh failed).
 */
class ReportInterceptor @Inject constructor() : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val what = "${request.method} ${path(request.url.encodedPath)}"
        val start = SystemClock.elapsedRealtime()
        fun took() = SystemClock.elapsedRealtime() - start
        val response =
            try {
                chain.proceed(request)
            } catch (e: IOException) {
                AppLog.event("api", "$what → ${e::class.simpleName} (${took()} ms)")
                throw e
            }
        AppLog.event("api", "$what → ${response.code} (${took()} ms)")
        return response
    }

    private companion object {
        val API_PREFIX = AvertlyApi.PLACEHOLDER_BASE.toHttpUrl().encodedPath
        const val IMAGES = "/api/image/serve/"

        // A picture's ID says whose it is, so only the kind of call stays
        fun path(encoded: String) =
            if (encoded.startsWith(IMAGES)) "$IMAGES…" else encoded.removePrefix(API_PREFIX)
    }
}
