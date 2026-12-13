package de.rimuru.avertly.data.server

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The connection test against an address the user typed: docs/technical/security.md#transport. */
@RunWith(AndroidJUnit4::class)
class ConnectionTestTest {
    private val server = MockWebServer().apply { start() }
    private val test = ConnectionTest(OkHttpClient())
    private val base = server.url("/").toString().trimEnd('/')

    @After fun stop() = server.close()

    private suspend fun answering(body: String): ConnectionResult {
        server.enqueue(MockResponse.Builder().body(body).build())
        return test.check(base)
    }

    @Test
    fun `the integration's client page is recognized`() = runTest {
        assertEquals(
            ConnectionResult.OK,
            answering("""<link rel="redirect_uri" href="auth-callback">"""),
        )
    }

    @Test
    fun `a huge answer is read only up to the size of a client page`() = runTest {
        assertEquals(
            ConnectionResult.NO_INTEGRATION,
            answering("x".repeat(1024 * 1024) + "redirect_uri"),
        )
    }
}
