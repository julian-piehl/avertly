package de.rimuru.avertly.data.report

import org.junit.Assert.assertEquals
import org.junit.Test

/** Hosts and Wi-Fi names in a bug report: docs/technical/security.md#bug-reports. */
class PlaceholdersTest {
    @Test
    fun `hosts are replaced by kind, the same one wherever it appears`() {
        val names = Placeholders()
        assertEquals("http://<local IP A>:8123", names.url("http://192.168.1.20:8123"))
        assertEquals("https://<domain A>/path", names.url("https://ha.example.org/path"))
        assertEquals("https://<Nabu Casa A>", names.url("https://abc123.ui.nabu.casa"))
        assertEquals("http://<local name A>:8123", names.url("http://homeassistant.local:8123"))
        assertEquals("http://<local IP B>", names.url("http://10.0.0.2"))
        assertEquals("http://<public IP A>", names.url("http://8.8.8.8"))
        assertEquals("http://<local IP C>:8123", names.url("http://[fd00::1]:8123"))
        // The same host again gets the same placeholder, in any case
        assertEquals("https://<domain A>:443", names.url("https://HA.example.org:443"))
        assertEquals("-", names.url(null))
    }

    @Test
    fun `every kind of local IP counts as local`() {
        for (host in listOf("169.254.1.2", "[::1]", "[fc00::1]", "[fe80::1]", "[febf::1]")) {
            assertEquals("http://<local IP A>", Placeholders().url("http://$host"))
        }
        assertEquals("http://<public IP A>", Placeholders().url("http://[2001:db8::1]"))
    }

    @Test
    fun `wifi names are numbered`() {
        val names = Placeholders()
        assertEquals("<network 1>", names.network("Home"))
        assertEquals("<network 2>", names.network("Cottage"))
        assertEquals("<network 1>", names.network("Home"))
    }
}
