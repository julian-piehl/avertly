package de.rimuru.avertly.devtools

import android.os.SystemClock
import de.rimuru.avertly.data.api.AvertlyApi
import java.io.IOException
import javax.inject.Inject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okio.Buffer

/**
 * Records each API call in the [ProtocolLog]: method, path, status, duration and JSON bodies, other
 * content only by type and size. Calls on an alarm or answering a silent check join its trace.
 */
class ProtocolInterceptor @Inject constructor(private val log: ProtocolLog) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val started = SystemClock.elapsedRealtime()
        val sent =
            request.body?.let { body ->
                if (body.contentType().isJson()) Buffer().also(body::writeTo).readUtf8() else null
            }
        val path = request.url.encodedPath.removePrefix(API_PREFIX)
        val call = "${request.method} $path"
        val key =
            ALARM.find(path)?.groupValues?.get(1)?.let { TraceKind.ALARM to it }
                ?: sent?.let { CHECK.find(it) }?.groupValues?.get(1)?.let { TraceKind.CHECK to it }
        fun record(outcome: String, received: String?) {
            val took = SystemClock.elapsedRealtime() - started
            val body =
                listOfNotNull(
                        sent?.let { "Sent:\n" + (ProtocolLog.redacted(it) ?: it) },
                        received?.let { "Received:\n$it" },
                    )
                    .joinToString("\n\n")
                    .ifEmpty { null }
            log.add(
                key?.first ?: TraceKind.CALL,
                key?.second,
                "$call → $outcome ($took ms)",
                body,
                started,
            )
        }
        val response =
            try {
                chain.proceed(request)
            } catch (e: IOException) {
                record(e.javaClass.simpleName, null)
                throw e
            }
        val type = response.body.contentType()
        val received =
            if (type.isJson()) {
                val text = response.peekBody(MAX_BODY).string()
                ProtocolLog.redacted(text) ?: text
            } else if (response.body.contentLength() != 0L) {
                "$type, ${response.body.contentLength()} bytes"
            } else null
        record("${response.code}", received)
        return response
    }

    private fun MediaType?.isJson() = this?.subtype == "json"

    private companion object {
        val API_PREFIX = AvertlyApi.PLACEHOLDER_BASE.toHttpUrl().encodedPath
        val ALARM = Regex("""^alarms/([^/?]+)""")
        val CHECK = Regex(""""check_id"\s*:\s*"([^"]+)"""")
        const val MAX_BODY = 256 * 1024L
    }
}
