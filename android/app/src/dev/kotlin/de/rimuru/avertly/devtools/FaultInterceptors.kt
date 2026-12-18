package de.rimuru.avertly.devtools

import java.io.IOException
import javax.inject.Inject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** API calls as the [Faults] switched on make them go wrong; inside the protocol, which sees it. */
class ApiFaultInterceptor @Inject constructor(private val faults: Faults) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (Fault.UNREACHABLE in faults) throw IOException("dev fault: HA unreachable")
        if (Fault.SLOW in faults) Thread.sleep(SLOW_MILLIS)
        if (
            Fault.STATUS_FAILS in faults &&
                request.method == "POST" &&
                STATUS.containsMatchIn(request.url.encodedPath)
        )
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(500)
                .message("dev fault")
                .body("""{"error":"dev_fault","message":"dev fault"}""".toResponseBody(JSON))
                .build()
        return chain.proceed(request)
    }

    private companion object {
        const val SLOW_MILLIS = 20_000L
        val STATUS = Regex("""/alarms/[^/]+/status$""")
        val JSON = "application/json".toMediaType()
    }
}

/**
 * The next token refresh answered with `invalid_grant`, as HA does for a revoked login, so the app
 * takes its real way out. Reads and records nothing of the call.
 */
class RevokedLoginInterceptor @Inject constructor(private val faults: Faults) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.encodedPath.endsWith(TOKEN_PATH) || !faults.takeRevokedLogin())
            return chain.proceed(request)
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(400)
            .message("dev fault")
            .body("""{"error":"invalid_grant"}""".toResponseBody(JSON))
            .build()
    }

    private companion object {
        const val TOKEN_PATH = "/auth/token"
        val JSON = "application/json".toMediaType()
    }
}
