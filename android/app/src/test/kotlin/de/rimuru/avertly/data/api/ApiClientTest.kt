package de.rimuru.avertly.data.api

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.auth.LoginTarget
import de.rimuru.avertly.data.auth.PendingLogin
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.auth.TokenClient
import de.rimuru.avertly.data.report.ReportInterceptor
import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.data.server.HttpPolicyInterceptor
import de.rimuru.avertly.di.NetworkModule
import de.rimuru.avertly.di.preferencesStore
import de.rimuru.avertly.testing.NoTools
import de.rimuru.avertly.testing.TestAead
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The API client as NetworkModule wires it: address, token and its renewal in the right order. */
@RunWith(AndroidJUnit4::class)
class ApiClientTest {
    private val server = MockWebServer().apply { start() }
    private val base = server.url("/").toString().trimEnd('/')
    private val dir: File = Files.createTempDirectory("api").toFile()
    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val addresses =
        object : AddressSource {
            override suspend fun candidates() = listOf(Address(base, AddressReason.ONLY_ADDRESS))

            override suspend fun httpAllowed(base: String) = true
        }

    private val session =
        Session(
            preferencesStore(storeScope) { File(dir, "auth.preferences_pb") },
            TestAead(),
            TokenClient(OkHttpClient()),
            addresses,
            { 1_765_000_000L },
        )

    private val api =
        NetworkModule.api(
            NetworkModule.plainHttp(HttpPolicyInterceptor(addresses), ReportInterceptor(), NoTools),
            CurrentAddressInterceptor(addresses),
            AuthInterceptor(session),
            NoTools,
        )

    private fun tokens(access: String) =
        MockResponse.Builder()
            .body(
                """{"access_token":"$access","expires_in":1800,"token_type":"Bearer",""" +
                    """"refresh_token":"refresh-secret"}"""
            )
            .build()

    @After
    fun stop() {
        storeScope.cancel()
        server.close()
    }

    @Test
    fun `a call goes to HA's address with the token, and once more with a new one after a 401`() =
        runTest {
            server.enqueue(tokens("access-1"))
            session.signIn(PendingLogin(LoginTarget(base), "state", "v".repeat(43)), "code")
            server.takeRequest()
            server.enqueue(MockResponse.Builder().code(401).build())
            server.enqueue(tokens("access-2"))
            server.enqueue(MockResponse.Builder().body("""{"kid":"k","renew":false}""").build())

            assertEquals("k", api.keyState("installation").kid)

            val refused = server.takeRequest()
            assertTrue(refused.url.encodedPath.endsWith("/installations/installation/key"))
            assertEquals("Bearer access-1", refused.headers["Authorization"])
            assertTrue("grant_type=refresh_token" in server.takeRequest().body!!.utf8())
            assertEquals("Bearer access-2", server.takeRequest().headers["Authorization"])
        }
}
