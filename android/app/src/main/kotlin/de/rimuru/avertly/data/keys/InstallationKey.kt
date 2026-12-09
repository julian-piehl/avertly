package de.rimuru.avertly.data.keys

import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.crypto.EnvelopeCrypto

/** The installation's key as fetched from the integration's API. */
class InstallationKey(val kid: String, val secret: ByteArray) {
    init {
        // AES-256 only: a shorter key would silently select AES-128 or AES-192
        require(
            Base64Url.decode(kid).size == EnvelopeCrypto.KID_SIZE &&
                secret.size == EnvelopeCrypto.KEY_SIZE
        ) {
            "not a protocol key"
        }
    }

    override fun toString() = "InstallationKey(kid=$kid, secret=<redacted>)"
}
