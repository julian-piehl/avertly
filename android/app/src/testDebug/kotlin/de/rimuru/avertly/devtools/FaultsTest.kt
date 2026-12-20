package de.rimuru.avertly.devtools

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Faults switched on in the development build: docs/technical/development/dev-app.md#dev-tools. */
@RunWith(AndroidJUnit4::class)
class FaultsTest {
    private val faults = Faults(ApplicationProvider.getApplicationContext())
    private val server = MockWebServer().apply { start() }
    private val client =
        OkHttpClient.Builder()
            .addInterceptor(ApiFaultInterceptor(faults))
            .addInterceptor(RevokedLoginInterceptor(faults))
            .build()

    @After fun stop() = server.close()

    private fun call(path: String, post: Boolean = false) =
        client
            .newCall(
                Request.Builder()
                    .url(server.url(path))
                    .apply { if (post) post("{}".toRequestBody()) }
                    .build()
            )
            .execute()
            .use { it.code }

    @Test
    fun `faults stay on until turned off, also for a new start`() {
        faults.set(Fault.SLOW, true)
        faults.set(Fault.UNREACHABLE, true)
        val restarted = Faults(ApplicationProvider.getApplicationContext())
        assertEquals(setOf(Fault.SLOW, Fault.UNREACHABLE), restarted.on.value)

        restarted.allOff()
        assertEquals(
            emptySet<Fault>(),
            Faults(ApplicationProvider.getApplicationContext()).on.value,
        )
    }

    @Test
    fun `with HA unreachable every call fails before it is sent`() {
        faults.set(Fault.UNREACHABLE, true)
        assertTrue(runCatching { call("/api/avertly/alarms") }.exceptionOrNull() is IOException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `failing status reports only hit status reports`() {
        faults.set(Fault.STATUS_FAILS, true)
        repeat(2) { server.enqueue(MockResponse.Builder().code(204).build()) }

        assertEquals(500, call("/api/avertly/alarms/a1/status", post = true))
        assertEquals(204, call("/api/avertly/alarms/a1/end", post = true))
        assertEquals(204, call("/api/avertly/alarms/a1"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a revoked login fails the next token call once, as HA answers it`() {
        faults.revokeLoginOnce()
        server.enqueue(MockResponse.Builder().code(200).build())
        val refresh = { form: FormBody ->
            client
                .newCall(Request.Builder().url(server.url("/auth/token")).post(form).build())
                .execute()
                .use { it.code to it.body.string() }
        }
        val form = FormBody.Builder().add("grant_type", "refresh_token").build()

        assertEquals(400 to """{"error":"invalid_grant"}""", refresh(form))
        assertEquals(200, refresh(form).first)
        assertEquals(1, server.requestCount)
    }
}
