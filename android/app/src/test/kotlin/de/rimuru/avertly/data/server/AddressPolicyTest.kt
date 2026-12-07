package de.rimuru.avertly.data.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/technical/security.md#transport */
class AddressPolicyTest {
    private val both =
        ServerConfig(
            internalUrl = "http://192.168.1.2:8123",
            externalUrl = "https://ha.example",
            homeSsids = setOf("Home"),
        )

    @Test
    fun `internal address only on the home Wi-Fi`() {
        assertEquals(
            Address("http://192.168.1.2:8123", AddressReason.HOME_WIFI),
            AddressPolicy.choose(both, "Home"),
        )
        assertEquals(
            Address("https://ha.example", AddressReason.AWAY),
            AddressPolicy.choose(both, "Cafe"),
        )
        assertEquals(
            Address("https://ha.example", AddressReason.AWAY),
            AddressPolicy.choose(both, null),
        )
    }

    @Test
    fun `http only on the home Wi-Fi unless always allowed`() {
        val internalOnly =
            ServerConfig(internalUrl = "http://192.168.1.2:8123", homeSsids = setOf("Home"))
        assertEquals("http://192.168.1.2:8123", AddressPolicy.choose(internalOnly, "Home").base)
        assertThrows(NoAddress.HttpBlocked::class.java) {
            AddressPolicy.choose(internalOnly, "Cafe")
        }
        assertEquals(
            "http://192.168.1.2:8123",
            AddressPolicy.choose(internalOnly.copy(allowHttpAlways = true), "Cafe").base,
        )
    }

    @Test
    fun `http is never allowed to an address that is not configured`() {
        assertTrue(AddressPolicy.httpAllowed(both, "Home", "http://192.168.1.2:8123"))
        assertFalse(AddressPolicy.httpAllowed(both, "Home", "http://192.168.1.3:8123"))
        assertFalse(
            AddressPolicy.httpAllowed(
                both.copy(allowHttpAlways = true),
                null,
                "http://evil.example",
            )
        )
        assertFalse(AddressPolicy.httpAllowed(both, "Cafe", "http://192.168.1.2:8123"))
    }

    @Test
    fun `addresses follow HA until changed manually`() {
        val entered = ServerConfig(internalUrl = "http://192.168.1.2:8123")
        assertEquals(
            ServerConfig(
                internalUrl = "http://192.168.1.2:8123",
                externalUrl = "https://ha.example",
            ),
            AddressPolicy.synced(entered, null, "https://ha.example/"),
        )
        assertEquals(
            "http://homeassistant.local:8123",
            AddressPolicy.synced(entered, "http://homeassistant.local:8123", null).internalUrl,
        )
        // Invalid values from HA are ignored, manual addresses are never touched
        assertEquals(entered, AddressPolicy.synced(entered, "not a url", null))
        val manual = entered.copy(manual = true)
        assertEquals(
            manual,
            AddressPolicy.synced(manual, "http://other:8123", "https://ha.example"),
        )
    }

    @Test
    fun `server name follows HA even with manual addresses, unless set by the user`() {
        val manual = ServerConfig(externalUrl = "https://ha.example", manual = true)
        val synced = AddressPolicy.synced(manual, "http://other:8123", null, "Home")
        assertEquals("https://ha.example", synced.externalUrl)
        assertEquals("Home", synced.serverName)
        assertEquals("Home", AddressPolicy.synced(synced, null, null, "").serverName)
        assertEquals("Parents", synced.copy(companionServerName = "Parents").serverName)
    }

    @Test
    fun `entered address is sorted as internal or external`() {
        assertTrue(AddressPolicy.isInternal("http://ha.example"))
        assertTrue(AddressPolicy.isInternal("https://homeassistant.local:8123"))
        assertTrue(AddressPolicy.isInternal("https://192.168.1.2:8123"))
        assertTrue(AddressPolicy.isInternal("https://172.20.0.5"))
        assertFalse(AddressPolicy.isInternal("https://172.32.0.5"))
        assertFalse(AddressPolicy.isInternal("https://ha.example"))
    }

    @Test
    fun `no address configured`() {
        assertThrows(NoAddress.NotConfigured::class.java) {
            AddressPolicy.choose(ServerConfig(), "Home")
        }
    }

    @Test
    fun `only bare base URLs are accepted`() {
        assertEquals(
            "https://ha.example:8123",
            AddressPolicy.normalize(" https://HA.example:8123/ "),
        )
        assertEquals(
            "http://homeassistant.local:8123",
            AddressPolicy.normalize("http://homeassistant.local:8123"),
        )
        listOf(
                "ha.example",
                "ftp://ha.example",
                "https://user:pw@ha.example",
                "https://ha.example/lovelace",
                "https://ha.example?x=1",
                "https://ha.example#x",
            )
            .forEach { assertNull(it, AddressPolicy.normalize(it)) }
    }
}
