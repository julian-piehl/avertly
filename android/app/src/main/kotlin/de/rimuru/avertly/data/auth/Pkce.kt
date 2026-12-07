package de.rimuru.avertly.data.auth

import de.rimuru.avertly.data.crypto.Base64Url
import java.security.MessageDigest
import java.security.SecureRandom

/** PKCE with S256 (RFC 7636); `plain` is never used. */
object Pkce {
    private const val VERIFIER_BYTES = 32
    private val random = SecureRandom()

    /** 32 random bytes as base64url: 43 characters, within the RFC's 43 to 128. */
    fun newVerifier(): String = Base64Url.encode(randomBytes(VERIFIER_BYTES))

    fun challenge(verifier: String): String =
        Base64Url.encode(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        )

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also(random::nextBytes)
}
