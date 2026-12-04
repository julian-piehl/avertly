package de.rimuru.avertly.data.crypto

import java.util.Base64

/** Strict base64url without padding. */
object Base64Url {
    private val alphabet = Regex("[A-Za-z0-9_-]*")

    fun encode(data: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(data)

    /** @throws IllegalArgumentException if [text] is not base64url without padding. */
    fun decode(text: String): ByteArray {
        require(alphabet.matches(text) && text.length % 4 != 1) { "not base64url without padding" }
        return Base64.getUrlDecoder().decode(text)
    }
}
