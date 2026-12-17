package de.rimuru.avertly.data.auth

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/technical/security.md#login-app; the tests run on the development build, which has its own
 * scheme and callback path (docs/technical/development.md#dev-app).
 */
class PkceAndLoginTest {
    @Test
    fun `challenge matches RFC 7636 appendix B`() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun `verifier is 43 unreserved characters and new each time`() {
        val verifier = Pkce.newVerifier()
        assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(verifier))
        assertNotEquals(verifier, Pkce.newVerifier())
    }

    private val coordinator = LoginCoordinator()

    private fun start(): Map<String, String?> {
        val url = coordinator.start("https://ha.example:8123/").toHttpUrl()
        assertEquals("/auth/authorize", url.encodedPath)
        return url.queryParameterNames.associateWith(url::queryParameter)
    }

    private fun callback(
        vararg parameters: Pair<String, String>,
        scheme: String = "de.rimuru.avertly.dev",
    ) = coordinator.check(scheme, "/auth-callback", parameters.toMap()::get)

    @Test
    fun `authorization request uses S256, state and the same host for client and callback`() {
        val query = start()
        assertEquals("code", query["response_type"])
        assertEquals("https://ha.example:8123/api/avertly/client", query["client_id"])
        assertEquals("https://ha.example:8123/api/avertly/auth-callback/dev", query["redirect_uri"])
        assertEquals("S256", query["code_challenge_method"])
        assertTrue(Regex("^[A-Za-z0-9_-]{22}$").matches(query["state"]!!))
        assertTrue(Regex("^[A-Za-z0-9_-]{43}$").matches(query["code_challenge"]!!))
    }

    @Test
    fun `matching callback yields the code and the verifier of its challenge once`() {
        val query = start()
        val result = callback("state" to query["state"]!!, "code" to "abc") as LoginResult.Code
        assertEquals("abc", result.code)
        assertEquals(query["code_challenge"], Pkce.challenge(result.login.verifier))
        assertNull(callback("state" to query["state"]!!, "code" to "abc"))
    }

    @Test
    fun `callbacks with wrong state, scheme or none pending are ignored`() {
        assertNull(callback("state" to "x", "code" to "abc"))
        val state = start()["state"]!!
        assertNull(callback("state" to state + "x", "code" to "abc"))
        assertNull(callback("code" to "abc"))
        assertNull(callback("state" to state, "code" to "abc", scheme = "https"))
        // The app's scheme belongs to the app installed next to it
        assertNull(callback("state" to state, "code" to "abc", scheme = "de.rimuru.avertly"))
        // The old scheme, which any app could register
        assertNull(callback("state" to state, "code" to "abc", scheme = "avertly"))
        // Still pending after the rejected attempts
        assertTrue(callback("state" to state, "code" to "abc") is LoginResult.Code)
    }

    @Test
    fun `a new login invalidates the previous state`() {
        val first = start()["state"]!!
        start()
        assertNull(callback("state" to first, "code" to "abc"))
    }

    @Test
    fun `errors and missing codes are denials`() {
        assertEquals(
            LoginResult.Denied("access_denied"),
            callback("state" to start()["state"]!!, "error" to "access_denied"),
        )
        assertEquals(LoginResult.Denied("no_code"), callback("state" to start()["state"]!!))
    }

    @Test
    fun `pending login does not print its verifier`() {
        val result = callback("state" to start()["state"]!!, "code" to "abc") as LoginResult.Code
        assertFalse(result.login.verifier in result.toString())
    }
}
