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
            internal = AddressSetting(ha = "http://192.168.1.2:8123"),
            external = AddressSetting(ha = "https://ha.example"),
        )

    @Test
    fun `internal address only on the home network`() {
        assertEquals(
            Address("http://192.168.1.2:8123", AddressReason.HOME),
            AddressPolicy.choose(both, home = true),
        )
        assertEquals(
            Address("https://ha.example", AddressReason.AWAY),
            AddressPolicy.choose(both, home = false),
        )
    }

    @Test
    fun `http only on the home network unless always allowed`() {
        val internalOnly = ServerConfig(internal = AddressSetting(own = "http://192.168.1.2:8123"))
        assertEquals("http://192.168.1.2:8123", AddressPolicy.choose(internalOnly, true).base)
        assertThrows(NoAddress.HttpBlocked::class.java) {
            AddressPolicy.choose(internalOnly, false)
        }
        assertEquals(
            "http://192.168.1.2:8123",
            AddressPolicy.choose(internalOnly.copy(allowHttpAlways = true), false).base,
        )
    }

    @Test
    fun `http is never allowed to an address that is not configured`() {
        assertTrue(AddressPolicy.httpAllowed(both, true, "http://192.168.1.2:8123"))
        assertFalse(AddressPolicy.httpAllowed(both, true, "http://192.168.1.3:8123"))
        assertFalse(
            AddressPolicy.httpAllowed(
                both.copy(allowHttpAlways = true),
                false,
                "http://evil.example",
            )
        )
        assertFalse(AddressPolicy.httpAllowed(both, false, "http://192.168.1.2:8123"))
    }

    @Test
    fun `the address entered during setup counts until HA reports one`() {
        val entered = AddressPolicy.entered("http://192.168.1.2:8123")
        assertEquals("http://192.168.1.2:8123", entered.internalUrl)
        assertEquals(AddressOrigin.ENTERED, entered.internalOrigin)

        val synced = AddressPolicy.synced(entered, "http://homeassistant.local:8123", null)
        assertEquals("http://homeassistant.local:8123", synced.internalUrl)
        assertEquals(AddressOrigin.HOME_ASSISTANT, synced.internalOrigin)
        // HA set back to "Automatic": the entered one is used again rather than none
        assertEquals(
            "http://192.168.1.2:8123",
            AddressPolicy.synced(synced, null, null).internalUrl,
        )
        // Invalid values from HA count as not set
        assertEquals(
            entered.internalUrl,
            AddressPolicy.synced(entered, "not a url", null).internalUrl,
        )
    }

    @Test
    fun `an address changed in the settings stays until reverted, each on its own`() {
        val manual =
            both.copy(internal = AddressPolicy.setManually(both.internal, "https://10.0.0.2:8123"))
        val synced = AddressPolicy.synced(manual, "http://192.168.1.9:8123", "https://new.example")
        assertEquals("https://10.0.0.2:8123", synced.internalUrl)
        assertEquals(AddressOrigin.ENTERED, synced.internalOrigin)
        // The other address still follows HA
        assertEquals("https://new.example", synced.externalUrl)

        val reverted = synced.copy(internal = AddressPolicy.followHa(synced.internal))
        assertEquals("http://192.168.1.9:8123", reverted.internalUrl)
        assertEquals(AddressOrigin.HOME_ASSISTANT, reverted.internalOrigin)
    }

    @Test
    fun `Home Assistant Link is used where HA has no own Internet address, like HA itself`() {
        val link = AddressPolicy.withLink(ServerConfig(), "https://abc.ui.nabu.casa")
        assertEquals("https://abc.ui.nabu.casa", link.externalUrl)
        assertEquals(AddressOrigin.LINK, link.externalOrigin)
        val own = AddressPolicy.synced(link, null, "https://ha.example")
        assertEquals("https://ha.example", own.externalUrl)
        // Never over http
        assertEquals(
            null,
            AddressPolicy.withLink(ServerConfig(), "http://abc.ui.nabu.casa").linkUrl,
        )
    }

    @Test
    fun `the next address is tried in the Companion app's order`() {
        val linked = AddressPolicy.withLink(both, "https://abc.ui.nabu.casa")
        assertEquals(
            listOf("http://192.168.1.2:8123", "https://ha.example", "https://abc.ui.nabu.casa"),
            AddressPolicy.candidates(linked, home = true).map { it.base },
        )
        // Away the local address is never tried, so no token goes to a stranger's device, even
        // over https
        val secure = linked.copy(internal = AddressSetting(ha = "https://homeassistant.local:8123"))
        assertEquals(
            listOf("https://ha.example", "https://abc.ui.nabu.casa"),
            AddressPolicy.candidates(secure, home = false).map { it.base },
        )
        // Without an own Internet address the Link stands in for it, like in HA, and a blocked
        // http address is skipped instead of failing
        val internalOnly =
            AddressPolicy.withLink(
                ServerConfig(internal = AddressSetting(ha = "http://192.168.1.2:8123")),
                "https://abc.ui.nabu.casa",
            )
        assertEquals(
            listOf(Address("https://abc.ui.nabu.casa", AddressReason.AWAY)),
            AddressPolicy.candidates(internalOnly, home = false),
        )
        val blocked = internalOnly.copy(external = AddressSetting(ha = "http://ha.example"))
        assertEquals(
            listOf(Address("https://abc.ui.nabu.casa", AddressReason.LINK)),
            AddressPolicy.candidates(blocked, home = false),
        )
    }

    @Test
    fun `server name follows HA even with manual addresses, unless set by the user`() {
        val manual =
            ServerConfig(external = AddressSetting(own = "https://ha.example", manual = true))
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
            AddressPolicy.choose(ServerConfig(), true)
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
