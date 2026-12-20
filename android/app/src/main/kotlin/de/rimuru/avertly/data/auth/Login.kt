package de.rimuru.avertly.data.auth

import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.data.crypto.Base64Url
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Where the app signs in; `client_id` and `redirect_uri` share its host
 * (docs/technical/system/login.md).
 */
data class LoginTarget(val base: String) {
    val clientId = "$base/api/avertly/client"
    // The development build has its own scheme, so the integration forwards to it on its own path
    val redirectUri = "$base/api/avertly/auth-callback" + if (BuildConfig.DEV_APP) "/dev" else ""
}

/** A login waiting for its callback; held in memory only and used once. */
data class PendingLogin(val target: LoginTarget, val state: String, val verifier: String) {
    override fun toString() = "PendingLogin(${target.base}, <redacted>)"
}

sealed interface LoginResult {
    data class Code(val login: PendingLogin, val code: String) : LoginResult {
        override fun toString() = "Code(<redacted>)"
    }

    /** HA reported an error, e.g. the user cancelled. */
    data class Denied(val error: String) : LoginResult
}

/**
 * Builds the authorization request and checks the callback (RFC 8252, RFC 7636). A callback is only
 * accepted for the pending login with a matching `state`; anything else is dropped.
 */
@Singleton
class LoginCoordinator @Inject constructor() {
    @Volatile private var pending: PendingLogin? = null
    private val results = Channel<LoginResult>(Channel.CONFLATED)

    val callbacks: Flow<LoginResult> = results.receiveAsFlow()

    /** Starts a new login and returns the URL to open; an earlier pending login becomes invalid. */
    fun start(base: String): String {
        val login =
            PendingLogin(
                LoginTarget(base.trimEnd('/')),
                state = Base64Url.encode(Pkce.randomBytes(STATE_BYTES)),
                verifier = Pkce.newVerifier(),
            )
        pending = login
        return "${login.target.base}/auth/authorize"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", login.target.clientId)
            .addQueryParameter("redirect_uri", login.target.redirectUri)
            .addQueryParameter("state", login.state)
            .addQueryParameter("code_challenge", Pkce.challenge(login.verifier))
            .addQueryParameter("code_challenge_method", "S256")
            .build()
            .toString()
    }

    /** @return false if the callback does not belong to the pending login and was ignored. */
    fun handleCallback(scheme: String?, path: String?, parameter: (String) -> String?): Boolean {
        val result = check(scheme, path, parameter) ?: return false
        results.trySend(result)
        return true
    }

    @Synchronized
    internal fun check(
        scheme: String?,
        path: String?,
        parameter: (String) -> String?,
    ): LoginResult? {
        val login = pending ?: return null
        if (scheme != CALLBACK_SCHEME || path != CALLBACK_PATH) return null
        val state = parameter("state") ?: return null
        if (!MessageDigest.isEqual(state.toByteArray(), login.state.toByteArray())) return null
        pending = null
        parameter("error")?.let {
            return LoginResult.Denied(it)
        }
        val code =
            parameter("code")?.takeIf { it.isNotEmpty() } ?: return LoginResult.Denied("no_code")
        return LoginResult.Code(login, code)
    }

    companion object {
        /**
         * The package, a reverse domain name as RFC 8252 section 7.1 requires for private-use
         * schemes; the development build's differs, so both can be installed.
         */
        const val CALLBACK_SCHEME = BuildConfig.APPLICATION_ID
        const val CALLBACK_PATH = "/auth-callback"
        private const val STATE_BYTES = 16
    }
}
