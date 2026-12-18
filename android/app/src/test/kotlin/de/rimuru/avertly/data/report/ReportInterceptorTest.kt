package de.rimuru.avertly.data.report

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Calls in the bug report's history: docs/technical/security.md#bug-reports. */
@RunWith(AndroidJUnit4::class)
class ReportInterceptorTest {
    private val log =
        ReportLog(ApplicationProvider.getApplicationContext(), CoroutineScope(SupervisorJob()))
            .also { AppLog.attach(it) }
    private val server = MockWebServer().apply { start() }
    private val client = OkHttpClient.Builder().addInterceptor(ReportInterceptor()).build()

    @After fun stop() = server.close()

    @Test
    fun `method, path and outcome, never host, query or picture`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(404).build())
        client
            .newCall(
                Request.Builder().url(server.url("/api/avertly/alarms?installation_id=x")).build()
            )
            .execute()
            .close()
        server.enqueue(MockResponse.Builder().code(200).build())
        client
            .newCall(Request.Builder().url(server.url("/api/image/serve/9e95c620/512x512")).build())
            .execute()
            .close()
        server.close()
        runCatching {
            client.newCall(Request.Builder().url(server.url("/auth/token")).build()).execute()
        }
            .onSuccess { throw AssertionError("reached a closed server") }
            .onFailure { assertTrue(it is IOException) }

        val details = log.entries().map { it.detail.replace(Regex("""\(\d+ ms\)"""), "(… ms)") }
        assertEquals(
            listOf(
                "GET alarms → 404 (… ms)",
                "GET /api/image/serve/… → 200 (… ms)",
                "GET /auth/token → ConnectException (… ms)",
            ),
            details,
        )
    }
}
