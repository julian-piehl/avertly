package de.rimuru.avertly.data.server

/** The Wi-Fi the device is on: its name and access point, each null when Android hides it. */
data class WifiName(val ssid: String?, val bssid: String?)

/**
 * What counts as home, like the Companion app: Ethernet or a VPN if switched on, or a home Wi-Fi by
 * name or access point (`BSSID:` entry). Only the network Android routes through counts, so a Wi-Fi
 * kept in the background does not. During setup also the network setup reached HA on. See
 * docs/technical/system/login.md#home-network.
 */
object HomeNetworks {
    /**
     * Entries starting with this name one access point instead of a Wi-Fi, as in the Companion app.
     */
    const val BSSID_PREFIX = "BSSID:"

    /** @param setupNetwork Android's ID of the network setup reached HA on, while setup runs. */
    fun isHome(
        config: ServerConfig,
        network: DefaultNetwork?,
        wifi: WifiName?,
        setupNetwork: String? = null,
    ): Boolean {
        if (network == null) return false
        if (network.id == setupNetwork) return true
        if (config.homeEthernet && network.ethernet) return true
        if (config.homeVpn && network.vpn) return true
        return network.wifi && wifi != null && config.homeSsids.any { matches(it, wifi) }
    }

    /** Whether a home network entry names this Wi-Fi. */
    fun matches(entry: String, wifi: WifiName?): Boolean {
        if (wifi == null) return false
        if (!entry.startsWith(BSSID_PREFIX, ignoreCase = true)) return entry == wifi.ssid
        return entry.substring(BSSID_PREFIX.length).trim().equals(wifi.bssid, ignoreCase = true)
    }
}
