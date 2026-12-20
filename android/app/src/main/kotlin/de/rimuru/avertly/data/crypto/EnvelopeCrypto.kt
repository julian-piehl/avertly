package de.rimuru.avertly.data.crypto

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Decryption failures, checked in this order. See docs/technical/system/protocol.md. */
enum class EnvelopeError(val code: String) {
    UNSUPPORTED_VERSION("unsupported_version"),
    MALFORMED("malformed"),
    UNKNOWN_KID("unknown_kid"),
    AUTH_FAILED("auth_failed"),
}

class EnvelopeException(val error: EnvelopeError) : Exception(error.code)

/** Push envelope encryption: AES-256-GCM with `avertly:<v>:<kid>` as additional data. */
object EnvelopeCrypto {
    const val VERSION = "1"
    const val KEY_SIZE = 32
    const val KID_SIZE = 8
    const val NONCE_SIZE = 12
    const val TAG_SIZE = 16
    const val MAX_PLAINTEXT = 1536

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private val random = SecureRandom()

    /** Decrypts intent extras with a key ring of kid to secret. */
    fun decrypt(extras: Map<String, String?>, keys: Map<String, ByteArray>): ByteArray {
        val version = extras["v"]
        if (version != VERSION) throw EnvelopeException(EnvelopeError.UNSUPPORTED_VERSION)
        val kid = extras["kid"]
        val raw =
            try {
                require(kid != null && Base64Url.decode(kid).size == KID_SIZE)
                Base64Url.decode(requireNotNull(extras["p"]))
            } catch (_: IllegalArgumentException) {
                throw EnvelopeException(EnvelopeError.MALFORMED)
            }
        if (raw.size < NONCE_SIZE + TAG_SIZE) throw EnvelopeException(EnvelopeError.MALFORMED)
        val secret = keys[kid] ?: throw EnvelopeException(EnvelopeError.UNKNOWN_KID)
        val cipher =
            cipher(Cipher.DECRYPT_MODE, secret, raw.copyOfRange(0, NONCE_SIZE), aad(version, kid))
        return try {
            cipher.doFinal(raw, NONCE_SIZE, raw.size - NONCE_SIZE)
        } catch (_: AEADBadTagException) {
            throw EnvelopeException(EnvelopeError.AUTH_FAILED)
        }
    }

    /** Encrypts a payload to `p`; the app only needs this for tests. */
    fun encrypt(
        kid: String,
        secret: ByteArray,
        plaintext: ByteArray,
        nonce: ByteArray = ByteArray(NONCE_SIZE).also(random::nextBytes),
    ): String {
        require(plaintext.size <= MAX_PLAINTEXT) { "plaintext exceeds $MAX_PLAINTEXT bytes" }
        require(nonce.size == NONCE_SIZE) { "nonce must be $NONCE_SIZE bytes" }
        val sealed =
            cipher(Cipher.ENCRYPT_MODE, secret, nonce, aad(VERSION, kid)).doFinal(plaintext)
        return Base64Url.encode(nonce + sealed)
    }

    private fun cipher(mode: Int, secret: ByteArray, nonce: ByteArray, aad: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(mode, SecretKeySpec(secret, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
            updateAAD(aad)
        }

    private fun aad(version: String, kid: String) = "avertly:$version:$kid".toByteArray()
}
