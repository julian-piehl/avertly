package de.rimuru.avertly.data.auth

import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.di.preferencesStore
import de.rimuru.avertly.testing.TestAead
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/technical/security.md#tokens-app */
class SessionTest {
    private val server = MockWebServer().apply { start() }
    private val base = server.url("/").toString().trimEnd('/')
    private val dir: File = Files.createTempDirectory("session").toFile()
    private var now = 1_765_000_000L
    private val login = PendingLogin(LoginTarget(base), "state", "verifier-".padEnd(43, 'v'))

    private val aead = TestAead()

    private val addresses =
        object : AddressSource {
            override suspend fun candidates() = listOf(Address(base, AddressReason.ONLY_ADDRESS))

            override suspend fun httpAllowed(base: String) = true
        }

    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private fun session() =
        Session(
            preferencesStore(storeScope) {
                File(dir, "auth.preferences_pb")
            },
            aead,
            TokenClient(OkHttpClient()),
            addresses,
            { now },
        )

    private fun tokens(
        access: String,
        refresh: String? = "refresh-secret",
        expiresIn: Long = 1800,
    ) =
        MockResponse.Builder()
            .body(
                """{"access_token":"$access","expires_in":$expiresIn,"token_type":"Bearer"""" +
                    (refresh?.let { ""","refresh_token":"$it"""" } ?: "") +
                    "}"
            )
            .build()

    private fun form() = server.takeRequest().body!!.utf8()

    @After
    fun stop() {
        storeScope.cancel()
        server.close()
    }

    @Test
    fun `code exchange sends verifier and client id of the login`() = runTest {
        server.enqueue(tokens("access-1"))
        session().signIn(login, "code-1")
        val form = form()
        assertTrue("grant_type=authorization_code" in form)
        assertTrue("code=code-1" in form)
        assertTrue("code_verifier=${login.verifier}" in form)
        assertTrue(
            "client_id=${java.net.URLEncoder.encode(login.target.clientId, "UTF-8")}" in form
        )
    }

    @Test
    fun `refresh token is stored encrypted, the access token not at all`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        assertTrue(session.signedIn.first())
        val stored =
            dir.walk().filter { it.isFile }.joinToString { it.readText(Charsets.ISO_8859_1) }
        assertFalse("refresh-secret" in stored)
        assertFalse("access-1" in stored)
    }

    @Test
    fun `access token is refreshed shortly before expiry with the login's client id`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        form()
        assertEquals("access-1", session.accessToken())
        now += 1800 - 30
        server.enqueue(tokens("access-2", refresh = null))
        assertEquals("access-2", session.accessToken())
        val form = form()
        assertTrue("grant_type=refresh_token" in form && "refresh_token=refresh-secret" in form)
        assertTrue(java.net.URLEncoder.encode(login.target.clientId, "UTF-8") in form)
    }

    @Test
    fun `a rejected refresh token signs out`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        session.invalidateAccessToken()
        server.enqueue(
            MockResponse.Builder().code(400).body("""{"error":"invalid_grant"}""").build()
        )
        assertTrue(runCatching { session.accessToken() }.exceptionOrNull() is InvalidGrantException)
        assertFalse(session.signedIn.first())
    }

    @Test
    fun `a login the Keystore can no longer open signs out`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        session.invalidateAccessToken()
        aead.loseKeyset()
        assertTrue(runCatching { session.accessToken() }.exceptionOrNull() is InvalidGrantException)
        assertFalse(session.signedIn.first())
    }

    @Test
    fun `sign out revokes the refresh token`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        form()
        server.enqueue(MockResponse.Builder().build())
        session.signOut()
        val revoke = server.takeRequest()
        assertEquals("/auth/revoke", revoke.url.encodedPath)
        assertEquals("token=refresh-secret", revoke.body!!.utf8())
        assertFalse(session.signedIn.first())
    }

    @Test
    fun `token errors never carry the response body`() = runTest {
        server.enqueue(MockResponse.Builder().code(500).body("refresh-secret echoed").build())
        val error = runCatching { session().signIn(login, "code-1") }.exceptionOrNull()!!
        assertFalse("refresh-secret" in error.message.orEmpty())
    }

    @Test
    fun `an answer that is no token response is a failed request that keeps the login`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        session.invalidateAccessToken()
        // e.g. cut short; a captive portal's page fails the same way
        server.enqueue(MockResponse.Builder().body("""{"access_token":"access-secret"""").build())
        val error = runCatching { session.accessToken() }.exceptionOrNull()
        assertTrue(error is IOException && error !is InvalidGrantException)
        assertFalse("access-secret" in error!!.stackTraceToString())
        assertTrue(session.signedIn.first())
    }

    @Test
    fun `the shown token expiry follows sign-in, refresh and sign-out`() = runTest {
        server.enqueue(tokens("access-1"))
        val session = session()
        session.signIn(login, "code-1")
        assertEquals(now + 1800, session.accessTokenExpiresAt.value)
        session.invalidateAccessToken()
        assertEquals(null, session.accessTokenExpiresAt.value)
        now += 100
        server.enqueue(tokens("access-2", refresh = null))
        session.accessToken()
        assertEquals(now + 1800, session.accessTokenExpiresAt.value)
        server.enqueue(MockResponse.Builder().build())
        session.signOut()
        assertEquals(null, session.accessTokenExpiresAt.value)
    }
}
