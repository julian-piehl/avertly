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
    fun `the local address only on the home network, also when it is the only one`() {
        // Away a stranger's device may have the same local IP, so it would get the token, even
        // over https
        val internalOnly =
            ServerConfig(internal = AddressSetting(own = "https://homeassistant.local:8123"))
        assertEquals(
            Address("https://homeassistant.local:8123", AddressReason.ONLY_ADDRESS),
            AddressPolicy.choose(internalOnly, home = true),
        )
        assertThrows(NoAddress.AwayFromHome::class.java) {
            AddressPolicy.choose(internalOnly, home = false)
        }
        // "http everywhere" does not change that
        val http =
            ServerConfig(
                internal = AddressSetting(own = "http://192.168.1.2:8123"),
                allowHttpAlways = true,
            )
        assertThrows(NoAddress.AwayFromHome::class.java) { AddressPolicy.choose(http, false) }
    }

    @Test
    fun `http only on the home network unless always allowed`() {
        val externalOnly = ServerConfig(external = AddressSetting(own = "http://ha.example"))
        assertEquals("http://ha.example", AddressPolicy.choose(externalOnly, true).base)
        assertThrows(NoAddress.HttpBlocked::class.java) {
            AddressPolicy.choose(externalOnly, false)
        }
        assertEquals(
            "http://ha.example",
            AddressPolicy.choose(externalOnly.copy(allowHttpAlways = true), false).base,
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
        // "http everywhere" covers the Internet address, never the local one
        val httpBoth =
            both.copy(external = AddressSetting(ha = "http://ha.example"), allowHttpAlways = true)
        assertTrue(AddressPolicy.httpAllowed(httpBoth, false, "http://ha.example"))
        assertFalse(AddressPolicy.httpAllowed(httpBoth, false, "http://192.168.1.2:8123"))
    }

    @Test
    fun `the address entered during setup counts until HA reports one`() {
        val entered = AddressPolicy.entered("http://192.168.1.2:8123")
        assertEquals("http://192.168.1.2:8123", entered.internalUrl)
        assertEquals(AddressOrigin.ENTERED, entered.internalOrigin)

        val synced =
            AddressPolicy.synced(
                entered,
                "http://homeassistant.local:8123",
                null,
                null,
                trusted = true,
            )
        assertEquals("http://homeassistant.local:8123", synced.internalUrl)
        assertEquals(AddressOrigin.HOME_ASSISTANT, synced.internalOrigin)
        // HA set back to "Automatic": the entered one is used again rather than none
        assertEquals(
            "http://192.168.1.2:8123",
            AddressPolicy.synced(synced, null, null, null, trusted = true).internalUrl,
        )
        // Invalid values from HA count as not set
        assertEquals(
            entered.internalUrl,
            AddressPolicy.synced(entered, "not a url", null, null, trusted = true).internalUrl,
        )
    }

    @Test
    fun `an address changed in the settings stays until reverted, each on its own`() {
        val manual =
            both.copy(internal = AddressPolicy.setManually(both.internal, "https://10.0.0.2:8123"))
        val synced =
            AddressPolicy.synced(
                manual,
                "http://192.168.1.9:8123",
                "https://new.example",
                null,
                trusted = true,
            )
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
        val link =
            AddressPolicy.withLink(ServerConfig(), "https://abc.ui.nabu.casa", trusted = true)
        assertEquals("https://abc.ui.nabu.casa", link.externalUrl)
        assertEquals(AddressOrigin.LINK, link.externalOrigin)
        val own = AddressPolicy.synced(link, null, "https://ha.example", null, trusted = true)
        assertEquals("https://ha.example", own.externalUrl)
        // Never over http
        assertEquals(
            null,
            AddressPolicy.withLink(ServerConfig(), "http://abc.ui.nabu.casa", trusted = true)
                .linkUrl,
        )
    }

    @Test
    fun `the next address is tried in the Companion app's order`() {
        val linked = AddressPolicy.withLink(both, "https://abc.ui.nabu.casa", trusted = true)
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
                trusted = true,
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
    fun `after setup a changed address waits for the user's OK`() {
        // E.g. a forged answer over http, or from a stranger's device on a network named like home
        val forged =
            AddressPolicy.synced(
                both,
                "http://192.168.1.2:8123",
                "https://attacker.example",
                null,
                trusted = false,
            )
        assertEquals("https://ha.example", forged.externalUrl)
        assertEquals(
            HaAddresses("http://192.168.1.2:8123", "https://attacker.example"),
            forged.proposed,
        )
        // HA reporting the current addresses again withdraws it
        assertNull(
            AddressPolicy.synced(
                    forged,
                    "http://192.168.1.2:8123",
                    "https://ha.example",
                    null,
                    trusted = false,
                )
                .proposed
        )

        val accepted = AddressPolicy.accept(forged)
        assertEquals("https://attacker.example", accepted.externalUrl)
        assertNull(accepted.proposed)
    }

    @Test
    fun `declined addresses stay as if changed manually, with HA's shown as the way back`() {
        val internal = "http://192.168.1.2:8123"
        val proposed =
            AddressPolicy.synced(both, internal, "https://new.example", null, trusted = false)
        val declined = AddressPolicy.decline(proposed)
        assertNull(declined.proposed)
        assertEquals("https://ha.example", declined.externalUrl)
        assertEquals(
            AddressSetting("https://new.example", "https://ha.example", true),
            declined.external,
        )
        // Further changes by HA leave the kept address alone and ask nothing
        val later =
            AddressPolicy.synced(declined, internal, "https://other.example", null, trusted = false)
        assertNull(later.proposed)
        assertEquals("https://ha.example", later.externalUrl)
        assertEquals("https://other.example", later.external.ha)
        assertEquals(
            "https://other.example",
            AddressPolicy.followHa(later.external).let {
                later.copy(external = it).externalUrl
            },
        )
    }

    @Test
    fun `only Home Assistant Link is remembered as declined`() {
        // Declined before declined addresses counted as changed manually
        val declined = both.copy(declined = HaAddresses(both.internal.ha, "https://new.example"))
        assertEquals(
            "https://new.example",
            AddressPolicy.synced(declined, both.internal.ha, "https://new.example", null, false)
                .proposed
                ?.external,
        )
    }

    @Test
    fun `a declined address HA newly set keeps the address unset`() {
        val external = ServerConfig(external = AddressSetting(ha = "https://ha.example"))
        val proposed =
            AddressPolicy.synced(
                external,
                "http://192.168.1.2:8123",
                "https://ha.example",
                null,
                trusted = false,
            )
        val declined = AddressPolicy.decline(proposed)
        assertNull(declined.internalUrl)
        assertEquals(AddressSetting("http://192.168.1.2:8123", null, true), declined.internal)
    }

    @Test
    fun `a change that leaves the addresses in use alone applies at once`() {
        val manual =
            both.copy(internal = AddressPolicy.setManually(both.internal, "https://10.0.0.2:8123"))
        val synced =
            AddressPolicy.synced(
                manual,
                "http://192.168.1.9:8123",
                "https://ha.example",
                null,
                trusted = false,
            )
        assertNull(synced.proposed)
        assertEquals("http://192.168.1.9:8123", synced.internal.ha)
    }

    @Test
    fun `Home Assistant Link only on Nabu Casa, and a new one waits too`() {
        assertNull(AddressPolicy.withLink(both, "https://abc.example", trusted = true).linkUrl)
        assertNull(
            AddressPolicy.withLink(both, "https://abc.ui.nabu.casa.example", trusted = true).linkUrl
        )
        val linked = AddressPolicy.withLink(both, "https://abc.ui.nabu.casa", trusted = true)
        val changed = AddressPolicy.withLink(linked, "https://xyz.ui.nabu.casa", trusted = false)
        assertEquals("https://abc.ui.nabu.casa", changed.linkUrl)
        assertEquals("https://xyz.ui.nabu.casa", changed.proposed?.link)
        // A declined Home Assistant Link is not asked again
        val declined = AddressPolicy.decline(changed)
        assertNull(
            AddressPolicy.withLink(declined, "https://xyz.ui.nabu.casa", trusted = false).proposed
        )
        // A proposal combines what HA's two answers report
        val combined =
            AddressPolicy.synced(
                changed,
                "http://192.168.1.2:8123",
                "https://new.example",
                null,
                trusted = false,
            )
        assertEquals(
            HaAddresses(
                "http://192.168.1.2:8123",
                "https://new.example",
                "https://xyz.ui.nabu.casa",
            ),
            combined.proposed,
        )
    }

    @Test
    fun `server name follows HA even with manual addresses, unless set by the user`() {
        val manual =
            ServerConfig(external = AddressSetting(own = "https://ha.example", manual = true))
        val synced = AddressPolicy.synced(manual, "http://other:8123", null, "Home", trusted = true)
        assertEquals("https://ha.example", synced.externalUrl)
        assertEquals("Home", synced.serverName)
        assertEquals(
            "Home",
            AddressPolicy.synced(synced, null, null, "", trusted = true).serverName,
        )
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
    fun `local hosts as far as the address tells`() {
        listOf(
                "https://homeassistant.local:8123",
                "http://homeassistant:8123",
                "https://10.0.0.2",
                "https://172.16.0.5",
                "https://192.168.1.2:8123",
                "https://169.254.10.1",
                "https://[fe80::1]:8123",
                "https://[fd00::2]",
            )
            .forEach { assertTrue(it, AddressPolicy.isLocalHost(it)) }
        listOf("https://ha.example.org", "https://172.32.0.5", "https://[2001:db8::1]:8123")
            .forEach { assertFalse(it, AddressPolicy.isLocalHost(it)) }
    }

    @Test
    fun `local network access is needed for a local address only`() {
        val local = AddressSetting(ha = "http://192.168.1.2:8123")
        val cloud = AddressSetting(ha = "https://ha.example.org")
        assertTrue(AddressPolicy.needsLocalNetwork(ServerConfig(internal = local)))
        assertTrue(AddressPolicy.needsLocalNetwork(ServerConfig(external = local)))
        assertFalse(AddressPolicy.needsLocalNetwork(ServerConfig(external = cloud)))
        assertFalse(
            AddressPolicy.needsLocalNetwork(ServerConfig(linkUrl = "https://x.ui.nabu.casa"))
        )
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
