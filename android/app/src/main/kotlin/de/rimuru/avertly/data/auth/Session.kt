package de.rimuru.avertly.data.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import de.rimuru.avertly.attempt
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.data.server.firstReachable
import de.rimuru.avertly.di.AuthStore
import de.rimuru.avertly.domain.push.Clock
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What survives a restart: stored encrypted, never logged (docs/technical/security.md). */
@Serializable private data class Credentials(val clientId: String, val refreshToken: String)

/**
 * The HA login: the refresh token stored encrypted with the Keystore-backed Tink key, the access
 * token in memory only. Refreshes go through whichever address is current, always with the
 * `client_id` of the login.
 */
@Singleton
class Session
@Inject
constructor(
    @param:AuthStore private val store: DataStore<Preferences>,
    private val aead: Aead,
    private val tokens: TokenClient,
    private val addresses: AddressSource,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    private var accessToken: String? = null
    private var expiresAt = 0L

    val signedIn: Flow<Boolean> = store.data.map { it[SEALED] != null }

    private val expiry = MutableStateFlow<Long?>(null)

    /** Unix seconds the current access token expires, null without one. */
    val accessTokenExpiresAt: StateFlow<Long?> = expiry.asStateFlow()

    suspend fun signIn(login: PendingLogin, code: String) = mutex.withLock {
        val response = tokens.exchange(login, code)
        val refreshToken = response.refreshToken ?: throw InvalidGrantException()
        save(Credentials(login.target.clientId, refreshToken))
        remember(response)
    }

    /** A valid access token, refreshed shortly before it expires. */
    suspend fun accessToken(): String = mutex.withLock {
        accessToken?.takeIf { clock.now() < expiresAt - REFRESH_MARGIN } ?: refresh().accessToken
    }

    /** After a 401: the next call refreshes. */
    suspend fun invalidateAccessToken() = mutex.withLock { forget() }

    /** Revokes the refresh token in HA (best effort) and forgets it. */
    suspend fun signOut() = mutex.withLock {
        credentials()?.let {
            attempt { addresses.firstReachable { a -> tokens.revoke(a.base, it.refreshToken) } }
        }
        store.edit { it.remove(SEALED) }
        forget()
    }

    private suspend fun refresh(): TokenResponse {
        val credentials =
            credentials()
                ?: run {
                    // Also drops credentials the Keystore can no longer open: signing in again
                    // helps
                    store.edit { it.remove(SEALED) }
                    throw InvalidGrantException()
                }
        val response =
            try {
                addresses.firstReachable {
                    tokens.refresh(it.base, credentials.clientId, credentials.refreshToken)
                }
            } catch (e: InvalidGrantException) {
                store.edit { it.remove(SEALED) }
                throw e
            }
        remember(response)
        return response
    }

    private fun remember(response: TokenResponse) {
        accessToken = response.accessToken
        expiresAt = clock.now() + response.expiresIn
        expiry.value = expiresAt
    }

    private fun forget() {
        accessToken = null
        expiry.value = null
    }

    /** Null without a login, or if the Keystore can no longer open it. */
    private suspend fun credentials(): Credentials? {
        val sealed = store.data.first()[SEALED] ?: return null
        return try {
            val plain = aead.decrypt(Base64Url.decode(sealed), ASSOCIATED_DATA)
            Json.decodeFromString(Credentials.serializer(), plain.decodeToString())
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private suspend fun save(credentials: Credentials) {
        val plain = Json.encodeToString(Credentials.serializer(), credentials).encodeToByteArray()
        store.edit { it[SEALED] = Base64Url.encode(aead.encrypt(plain, ASSOCIATED_DATA)) }
    }

    private companion object {
        val SEALED = stringPreferencesKey("credentials")
        val ASSOCIATED_DATA = "avertly credentials".encodeToByteArray()
        const val REFRESH_MARGIN = 60L
    }
}
