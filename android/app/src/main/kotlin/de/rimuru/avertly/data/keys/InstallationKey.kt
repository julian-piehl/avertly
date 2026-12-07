package de.rimuru.avertly.data.keys

/** The installation's key as fetched from the integration's API. */
class InstallationKey(val kid: String, val secret: ByteArray) {
    override fun toString() = "InstallationKey(kid=$kid, secret=<redacted>)"
}
