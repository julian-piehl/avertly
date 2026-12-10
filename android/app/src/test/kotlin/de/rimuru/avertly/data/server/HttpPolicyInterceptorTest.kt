package de.rimuru.avertly.data.server

import java.io.IOException
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HttpPolicyInterceptorTest {
    private val server = MockWebServer().apply { start() }
    private var allowed = setOf<String>()
    private val addresses =
        object : AddressSource {
            override suspend fun candidates() = throw NoAddress.NotConfigured

            override suspend fun httpAllowed(base: String) = base in allowed
        }
    private val client =
        OkHttpClient.Builder().addNetworkInterceptor(HttpPolicyInterceptor(addresses)).build()
    private val base = "http://${server.hostName}:${server.port}"

    @After fun stop() = server.close()

    private fun get() = client.newCall(Request.Builder().url("$base/api/").build()).execute()

    @Test
    fun `plain http is blocked before anything is sent`() {
        assertThrows(IOException::class.java) { get() }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `plain http passes when the policy allows it`() {
        allowed = setOf(base)
        server.enqueue(MockResponse.Builder().body("ok").build())
        get().use { assertEquals(200, it.code) }
    }
}
