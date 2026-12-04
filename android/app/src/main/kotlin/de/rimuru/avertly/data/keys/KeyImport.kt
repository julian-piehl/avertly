package de.rimuru.avertly.data.keys

import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.crypto.EnvelopeCrypto

/** An installation key, e.g. pasted in the prototype format. */
class ImportedKey(val kid: String, val secret: ByteArray) {
    override fun toString() = "ImportedKey(kid=$kid, secret=<redacted>)"
}

/** Prototype paste format `avk1.<kid>.<key>`, see docs/technical/protocol.md. */
object KeyImport {
    const val PREFIX = "avk1"

    /** @return the key, or null if [text] is not a valid export. */
    fun parse(text: String): ImportedKey? {
        val parts = text.trim().split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return null
        return try {
            val kid = Base64Url.decode(parts[1])
            val secret = Base64Url.decode(parts[2])
            if (kid.size == EnvelopeCrypto.KID_SIZE && secret.size == EnvelopeCrypto.KEY_SIZE) {
                ImportedKey(parts[1], secret)
            } else {
                null
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
