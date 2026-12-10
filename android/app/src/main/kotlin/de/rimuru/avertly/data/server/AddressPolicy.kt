package de.rimuru.avertly.data.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Addresses and home network, set during setup; not secret. */
@Serializable
data class ServerConfig(
    @SerialName("internal_url") val internalUrl: String? = null,
    @SerialName("external_url") val externalUrl: String? = null,
    /** Wi-Fi names, or `BSSID:` entries for single access points. */
    @SerialName("home_ssids") val homeSsids: Set<String> = emptySet(),
    @SerialName("home_ethernet") val homeEthernet: Boolean = false,
    /** Any VPN; with an http address only after a warning, as Android does not tell which. */
    @SerialName("home_vpn") val homeVpn: Boolean = false,
    @SerialName("allow_http_always") val allowHttpAlways: Boolean = false,
    /** The user changed an address, so it no longer follows Home Assistant's settings. */
    @SerialName("manual") val manual: Boolean = false,
    /** HA's own name, which the Companion app uses as default server name. */
    @SerialName("ha_name") val haName: String? = null,
    /** Set by the user only if the server is named differently in the Companion app. */
    @SerialName("companion_server_name") val companionServerName: String? = null,
) {
    val hasHomeNetwork: Boolean
        get() = homeSsids.isNotEmpty() || homeEthernet || homeVpn

    val usesHttp: Boolean
        get() = listOfNotNull(internalUrl, externalUrl).any(AddressPolicy::isHttp)

    /** The name to select the server with in the Companion app. */
    val serverName: String?
        get() = companionServerName ?: haName
}

enum class AddressReason {
    /** On the home network, so the internal address is used. */
    HOME,
    /** Away from home, or no home network set: the external address. */
    AWAY,
    /** The only address set. */
    ONLY_ADDRESS,
}

data class Address(val base: String, val reason: AddressReason)

/** An IOException so that OkHttp passes it through interceptors unchanged. */
sealed class NoAddress(message: String) : java.io.IOException(message) {
    data object NotConfigured : NoAddress("no address set")

    /** The address to use is http, and http is only allowed on the home network. */
    data object HttpBlocked : NoAddress("http only on the home network")
}

/**
 * Chooses the address like the Companion app (docs/technical/security.md#transport): the internal
 * one only on the home network ([HomeNetworks]), otherwise the external one; plain http only on the
 * home network unless always allowed. A stranger's device with the same local IP never gets a
 * token.
 */
object AddressPolicy {
    fun choose(config: ServerConfig, home: Boolean): Address {
        val internal = config.internalUrl
        val external = config.externalUrl
        val (base, reason) =
            when {
                internal != null && external != null ->
                    if (home) internal to AddressReason.HOME else external to AddressReason.AWAY
                internal != null -> internal to AddressReason.ONLY_ADDRESS
                external != null -> external to AddressReason.ONLY_ADDRESS
                else -> throw NoAddress.NotConfigured
            }
        if (isHttp(base) && !httpAllowed(config, home, base)) throw NoAddress.HttpBlocked
        return Address(base.trimEnd('/'), reason)
    }

    fun isHttp(url: String) = url.startsWith("http://", ignoreCase = true)

    /**
     * Plain http only to a configured address, and only on the home network unless always allowed.
     */
    fun httpAllowed(config: ServerConfig, home: Boolean, base: String): Boolean {
        val configured =
            listOfNotNull(config.internalUrl, config.externalUrl).map { it.trimEnd('/') }
        return base.trimEnd('/') in configured && (home || config.allowHttpAlways)
    }

    /**
     * Takes over HA's internal and external URL unless the user changed the addresses. An address
     * HA does not know is kept, e.g. the one entered during setup.
     */
    fun synced(
        config: ServerConfig,
        haInternal: String?,
        haExternal: String?,
        haName: String? = null,
    ): ServerConfig {
        val named = config.copy(haName = haName?.takeIf { it.isNotBlank() } ?: config.haName)
        if (config.manual) return named
        return named.copy(
            internalUrl = haInternal?.let(::normalize) ?: config.internalUrl,
            externalUrl = haExternal?.let(::normalize) ?: config.externalUrl,
        )
    }

    /** Where an address entered during setup belongs: http or a local host is internal. */
    fun isInternal(base: String): Boolean {
        val host = base.substringAfter("://").substringBefore(':')
        return isHttp(base) ||
            host.endsWith(".local") ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(host)
    }

    /** Accepts `http(s)://host[:port]` only: no path, query, user info or fragment. */
    fun normalize(input: String): String? {
        val url = input.trim().trimEnd('/')
        val match = BASE_URL.matchEntire(url) ?: return null
        return match.value.lowercase()
    }

    private val BASE_URL = Regex("^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?$", RegexOption.IGNORE_CASE)
}
