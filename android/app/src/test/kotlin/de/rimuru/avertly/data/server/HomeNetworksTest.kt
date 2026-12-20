package de.rimuru.avertly.data.server

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What counts as home, like the Companion app: docs/technical/system/login.md. */
class HomeNetworksTest {
    private val wifi = DefaultNetwork("wifi", internet = true, wifi = true)
    private val ethernet = DefaultNetwork("ethernet", internet = true, ethernet = true)
    private val vpn = DefaultNetwork("vpn", internet = true, vpn = true)
    private val mobile = DefaultNetwork("mobile", internet = true)
    private val home = WifiName("Home", "aa:bb:cc:dd:ee:ff")
    private val config = ServerConfig(homeSsids = setOf("Home"))

    @Test
    fun `a home Wi-Fi counts while the device uses it`() {
        assertTrue(HomeNetworks.isHome(config, wifi, home))
        assertFalse(HomeNetworks.isHome(config, wifi, WifiName("Cafe", null)))
        // Android hides the name without location access
        assertFalse(HomeNetworks.isHome(config, wifi, null))
        // Still connected, but the device uses mobile data, e.g. the Wi-Fi has no internet
        assertFalse(HomeNetworks.isHome(config, mobile, home))
        assertFalse(HomeNetworks.isHome(config, null, home))
    }

    @Test
    fun `during setup the network it reached HA on counts, without a home network`() {
        val none = ServerConfig()
        assertTrue(HomeNetworks.isHome(none, wifi, null, setupNetwork = "wifi"))
        // Another network, e.g. mobile data after leaving the Wi-Fi, is not home
        assertFalse(HomeNetworks.isHome(none, mobile, null, setupNetwork = "wifi"))
        assertFalse(HomeNetworks.isHome(none, null, null, setupNetwork = "wifi"))
        assertFalse(HomeNetworks.isHome(none, wifi, null))
    }

    @Test
    fun `a BSSID entry names one access point, in any case`() {
        val accessPoint = ServerConfig(homeSsids = setOf("BSSID:AA:BB:CC:DD:EE:FF"))
        assertTrue(HomeNetworks.isHome(accessPoint, wifi, home))
        assertFalse(HomeNetworks.isHome(accessPoint, wifi, home.copy(bssid = "aa:bb:cc:dd:ee:00")))
        // Same name, other access point: the name alone is not in the list
        assertFalse(HomeNetworks.isHome(accessPoint, wifi, WifiName("Home", null)))
    }

    @Test
    fun `Ethernet and VPN count only when switched on, without the Wi-Fi name`() {
        assertFalse(HomeNetworks.isHome(config, ethernet, null))
        assertFalse(HomeNetworks.isHome(config, vpn, null))
        assertTrue(HomeNetworks.isHome(config.copy(homeEthernet = true), ethernet, null))
        assertTrue(HomeNetworks.isHome(ServerConfig(homeVpn = true), vpn, null))
        assertFalse(HomeNetworks.isHome(ServerConfig(homeVpn = true), ethernet, null))
    }
}
