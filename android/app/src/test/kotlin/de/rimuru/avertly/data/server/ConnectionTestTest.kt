package de.rimuru.avertly.data.server

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.report.ReportInterceptor
import de.rimuru.avertly.di.NetworkModule
import de.rimuru.avertly.testing.NoTools
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The connection test against an address the user typed: docs/technical/security.md#transport. */
@RunWith(AndroidJUnit4::class)
class ConnectionTestTest {
    private val server = MockWebServer().apply { start() }
    // The plain client as the app builds it, which follows no redirects
    private val test =
        ConnectionTest(
            NetworkModule.plainHttp(
                HttpPolicyInterceptor(
                    object : AddressSource {
                        override suspend fun candidates() = emptyList<Address>()

                        override suspend fun httpAllowed(base: String) = true
                    }
                ),
                ReportInterceptor(),
                NoTools,
            )
        )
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

    @Test
    fun `Home Assistant without the integration is told apart`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        assertEquals(ConnectionResult.NO_INTEGRATION, test.check(base))
    }

    @Test
    fun `a redirect is not followed, even to a client page`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "$base/elsewhere").build()
        )
        server.enqueue(MockResponse.Builder().body("redirect_uri").build())
        assertEquals(ConnectionResult.NO_INTEGRATION, test.check(base))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an address nothing answers at is unreachable`() = runTest {
        server.close()
        assertEquals(ConnectionResult.UNREACHABLE, test.check(base))
    }
}
