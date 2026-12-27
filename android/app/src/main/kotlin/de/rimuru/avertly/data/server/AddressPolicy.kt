package de.rimuru.avertly.data.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One address: what Home Assistant reports and what the user entered. It follows HA unless changed
 * in the settings; an address entered during setup counts only until HA reports one.
 */
@Serializable
data class AddressSetting(
    /** HA's own URL setting as last reported; null when not set there ("Automatic"). */
    @SerialName("ha") val ha: String? = null,
    /** Entered during setup or in the settings. */
    @SerialName("own") val own: String? = null,
    /** Changed in the settings: no longer follows HA. */
    @SerialName("manual") val manual: Boolean = false,
)

/** The addresses Home Assistant reports: its two URL settings and Home Assistant Link. */
@Serializable
data class HaAddresses(
    @SerialName("internal") val internal: String? = null,
    @SerialName("external") val external: String? = null,
    @SerialName("link") val link: String? = null,
)

/** Where the address in use comes from, shown next to it. */
enum class AddressOrigin {
    HOME_ASSISTANT,
    /** Nabu Casa's remote access, which HA uses when it has no own Internet address. */
    LINK,
    ENTERED,
}

/** Addresses and home network, set during setup; not secret. */
@Serializable
data class ServerConfig(
    /** HA's "Local network" URL. */
    @SerialName("internal") val internal: AddressSetting = AddressSetting(),
    /** HA's "Internet" URL. */
    @SerialName("external") val external: AddressSetting = AddressSetting(),
    /** Home Assistant Link as last reported by the integration; https only. */
    @SerialName("link_url") val linkUrl: String? = null,
    /** Wi-Fi names, or `BSSID:` entries for single access points. */
    @SerialName("home_ssids") val homeSsids: Set<String> = emptySet(),
    @SerialName("home_ethernet") val homeEthernet: Boolean = false,
    /** Any VPN; with an http address only after a warning, as Android does not tell which. */
    @SerialName("home_vpn") val homeVpn: Boolean = false,
    @SerialName("allow_http_always") val allowHttpAlways: Boolean = false,
    /** HA's own name, which the Companion app uses as default server name. */
    @SerialName("ha_name") val haName: String? = null,
    /** Set by the user only if the server is named differently in the Companion app. */
    @SerialName("companion_server_name") val companionServerName: String? = null,
    /** Reported by HA, changing an address in use, and waiting for the user's OK. */
    @SerialName("proposed") val proposed: HaAddresses? = null,
    /**
     * A proposal the user turned down; the same one is not asked again. Only Home Assistant Link
     * can still differ from it, since declined addresses count as changed manually.
     */
    @SerialName("declined") val declined: HaAddresses? = null,
) {
    /** What HA reported last and is in use. */
    val reported: HaAddresses
        get() = HaAddresses(internal.ha, external.ha, linkUrl)

    val internalUrl: String?
        get() = if (internal.manual) internal.own else internal.ha ?: internal.own

    /** Like HA itself: its own Internet address, else Home Assistant Link. */
    val externalUrl: String?
        get() = if (external.manual) external.own else external.ha ?: linkUrl ?: external.own

    val internalOrigin: AddressOrigin?
        get() = origin(internal, link = null)

    val externalOrigin: AddressOrigin?
        get() = origin(external, linkUrl)

    private fun origin(setting: AddressSetting, link: String?): AddressOrigin? =
        when {
            setting.manual -> AddressOrigin.ENTERED.takeIf { setting.own != null }
            setting.ha != null -> AddressOrigin.HOME_ASSISTANT
            link != null -> AddressOrigin.LINK
            setting.own != null -> AddressOrigin.ENTERED
            else -> null
        }

    val hasHomeNetwork: Boolean
        get() = homeSsids.isNotEmpty() || homeEthernet || homeVpn

    val usesHttp: Boolean
        get() = listOfNotNull(internalUrl, externalUrl).any(AddressPolicy::isHttp)

    /** The Internet address is http: the only one "http everywhere" can allow away from home. */
    val externalUsesHttp: Boolean
        get() = externalUrl?.let(AddressPolicy::isHttp) == true

    /** Only the local address: away from home Avertly cannot reach HA, so nothing gets back. */
    val noWayBack: Boolean
        get() = internalUrl != null && externalUrl == null

    /** The name to select the server with in the Companion app. */
    val serverName: String?
        get() = companionServerName ?: haName
}

enum class AddressReason {
    /** On the home network, so the internal address is used first. */
    HOME,
    /** Away from home, or no home network set: the external address. */
    AWAY,
    /** The only address set. */
    ONLY_ADDRESS,
    /** Home Assistant Link, tried when the others fail. */
    LINK,
}

data class Address(val base: String, val reason: AddressReason)

/** An IOException so that OkHttp passes it through interceptors unchanged. */
sealed class NoAddress(message: String) : java.io.IOException(message) {
    data object NotConfigured : NoAddress("no address set")

    /** The address to use is http, and http is only allowed on the home network. */
    data object HttpBlocked : NoAddress("http only on the home network")

    /** Away from home with only a local address, which is never used there. */
    data object AwayFromHome : NoAddress("local address only on the home network")
}

/**
 * Chooses the address like the Companion app (docs/technical/security.md#transport): the internal
 * one only on the home network ([HomeNetworks]), also when it is the only one, otherwise the
 * external one; plain http only on the home network unless always allowed. A stranger's device with
 * the same local IP never gets a token.
 */
object AddressPolicy {
    /** The address to use first; see [candidates]. */
    fun choose(config: ServerConfig, home: Boolean): Address = candidates(config, home).first()

    /**
     * The addresses to try in this order, like the Companion app: at home the local one, then the
     * Internet one; away only the Internet one, never the local one. Home Assistant Link comes last
     * as a fallback when known. Addresses http may not go to right now are left out.
     *
     * @throws NoAddress if none is left
     */
    fun candidates(config: ServerConfig, home: Boolean): List<Address> {
        val internal = config.internalUrl
        val external = config.externalUrl
        val wanted =
            when {
                internal != null && external != null ->
                    if (home)
                        listOf(
                            Address(internal, AddressReason.HOME),
                            Address(external, AddressReason.HOME),
                        )
                    else listOf(Address(external, AddressReason.AWAY))
                internal != null ->
                    if (home) listOf(Address(internal, AddressReason.ONLY_ADDRESS)) else emptyList()
                external != null -> listOf(Address(external, AddressReason.ONLY_ADDRESS))
                else -> throw NoAddress.NotConfigured
            } + listOfNotNull(config.linkUrl?.let { Address(it, AddressReason.LINK) })
        if (wanted.isEmpty()) throw NoAddress.AwayFromHome
        val usable =
            wanted
                .map { it.copy(base = it.base.trimEnd('/')) }
                .distinctBy { it.base }
                .filter { !isHttp(it.base) || httpAllowed(config, home, it.base) }
        return usable.ifEmpty { throw NoAddress.HttpBlocked }
    }

    fun isHttp(url: String) = url.startsWith("http://", ignoreCase = true)

    /**
     * Plain http only to a configured address, and only on the home network; "http everywhere"
     * allows the Internet address away from home too, never the local one.
     */
    fun httpAllowed(config: ServerConfig, home: Boolean, base: String): Boolean {
        val allowed =
            if (home) listOfNotNull(config.internalUrl, config.externalUrl)
            else listOfNotNull(config.externalUrl.takeIf { config.allowHttpAlways })
        return base.trimEnd('/') in allowed.map { it.trimEnd('/') }
    }

    /**
     * Takes over HA's "Local network" and "Internet" URL and its name. Addresses changed in the
     * settings keep their own value; HA's is still remembered, so the user can go back to it.
     *
     * With [trusted] every change applies at once; otherwise a change to an address in use becomes
     * [ServerConfig.proposed]. An answer over http, or from a stranger's device on a network named
     * like home, could else send the login elsewhere for good
     * (docs/technical/security.md#transport).
     */
    fun synced(
        config: ServerConfig,
        haInternal: String?,
        haExternal: String?,
        haName: String?,
        trusted: Boolean,
    ): ServerConfig =
        report(
            config.copy(haName = haName?.takeIf { it.isNotBlank() } ?: config.haName),
            trusted,
        ) {
            it.copy(
                internal = haInternal?.let(::normalize),
                external = haExternal?.let(::normalize),
            )
        }

    /**
     * Home Assistant Link from the integration, like [synced]; only Nabu Casa's https addresses.
     */
    fun withLink(config: ServerConfig, link: String?, trusted: Boolean): ServerConfig =
        report(config, trusted) { it.copy(link = link?.let(::normalize)?.takeIf(::isLink)) }

    private fun report(
        config: ServerConfig,
        trusted: Boolean,
        change: (HaAddresses) -> HaAddresses,
    ): ServerConfig {
        val current = config.reported
        val next = change(config.proposed ?: current)
        val applied = applied(config, next)
        return when {
            next == current -> config.copy(proposed = null)
            trusted || sameInUse(config, applied) -> applied
            next.copy(link = current.link) == current && next.link == config.declined?.link ->
                config.copy(proposed = null)
            else -> config.copy(proposed = next)
        }
    }

    /** The proposed addresses are used from now on. */
    fun accept(config: ServerConfig): ServerConfig =
        config.proposed?.let { applied(config, it).copy(declined = null) } ?: config

    /**
     * The addresses in use stay, as if changed manually, so HA's are shown next to them with the
     * way back; HA reporting the same Home Assistant Link again asks no more.
     */
    fun decline(config: ServerConfig): ServerConfig {
        val proposed = config.proposed ?: return config
        fun kept(setting: AddressSetting, inUse: String?, reported: String?) =
            if (reported == setting.ha) setting
            else setting.copy(ha = reported, own = inUse, manual = true)
        return config.copy(
            internal = kept(config.internal, config.internalUrl, proposed.internal),
            external = kept(config.external, config.externalUrl, proposed.external),
            proposed = null,
            declined = proposed,
        )
    }

    private fun applied(config: ServerConfig, addresses: HaAddresses) =
        config.copy(
            internal = config.internal.copy(ha = addresses.internal),
            external = config.external.copy(ha = addresses.external),
            linkUrl = addresses.link,
            proposed = null,
        )

    private fun sameInUse(a: ServerConfig, b: ServerConfig) =
        a.internalUrl == b.internalUrl && a.externalUrl == b.externalUrl && a.linkUrl == b.linkUrl

    /** Home Assistant Link's addresses: https on Nabu Casa's domain. */
    fun isLink(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) &&
            url.substringAfter("://").substringBefore(':').endsWith(".ui.nabu.casa")

    /** The address entered during setup: sorted by its form, used until HA reports one. */
    fun entered(base: String): ServerConfig =
        if (isInternal(base)) ServerConfig(internal = AddressSetting(own = base))
        else ServerConfig(external = AddressSetting(own = base))

    /** Changed in the settings: stays until reverted, even if HA reports another one. */
    fun setManually(setting: AddressSetting, url: String?) = setting.copy(own = url, manual = true)

    /** Back to HA's value; the own one stays as fallback while HA has none. */
    fun followHa(setting: AddressSetting) = setting.copy(manual = false)

    /** Where an address entered during setup belongs: http or a local host is internal. */
    fun isInternal(base: String): Boolean = isHttp(base) || isLocalHost(base)

    /**
     * The host is on the local network as far as the address tells: a private or link-local IP, a
     * `.local` name or a name without a dot.
     */
    fun isLocalHost(base: String): Boolean {
        val authority = base.substringAfter("://").substringBefore('/')
        if (authority.startsWith('[')) {
            val ip = authority.substring(1).substringBefore(']').lowercase()
            return ip.startsWith("fe80:") || ip.startsWith("fc") || ip.startsWith("fd")
        }
        val host = authority.substringBefore(':').lowercase()
        return host.endsWith(".local") ||
            '.' !in host ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(host)
    }

    /**
     * Android 17 lets an app reach the local network only with a permission: needed while the
     * "Local network" address or another one with a local host is set.
     */
    fun needsLocalNetwork(config: ServerConfig): Boolean =
        config.internalUrl != null || listOfNotNull(config.externalUrl).any(::isLocalHost)

    /** Accepts `http(s)://host[:port]` only: no path, query, user info or fragment. */
    fun normalize(input: String): String? {
        val url = input.trim().trimEnd('/')
        val match = BASE_URL.matchEntire(url) ?: return null
        return match.value.lowercase()
    }

    private val BASE_URL = Regex("^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?$", RegexOption.IGNORE_CASE)
}
