package de.rimuru.avertly.ui.home

import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSetting
import de.rimuru.avertly.data.server.Answered
import de.rimuru.avertly.data.server.ServerConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/** The address shown as in use: docs/technical/architecture.md#login */
class AddressChoiceTest {
    private val local = "https://10.0.0.2:8123"
    private val internet = "https://ha.example"
    private val config =
        ServerConfig(
            internal = AddressSetting(ha = local),
            external = AddressSetting(ha = internet),
        )

    @Test
    fun `the address that answered is shown, with the one that did not`() {
        val answered = Answered(Address(internet, AddressReason.HOME), listOf(local))

        assertEquals(
            AddressChoice.Using(Address(internet, AddressReason.HOME), listOf(local)),
            addressChoice(config, home = true, answered),
        )
    }

    @Test
    fun `without an answer yet, the first address to try is shown`() {
        assertEquals(
            AddressChoice.Using(Address(local, AddressReason.HOME)),
            addressChoice(config, home = true, answered = null),
        )
    }

    @Test
    fun `an answer from an address no longer to try does not count`() {
        // Away, only the Internet address is tried; the local one answered at home earlier
        val answered = Answered(Address(local, AddressReason.HOME), emptyList())

        assertEquals(
            AddressChoice.Using(Address(internet, AddressReason.AWAY)),
            addressChoice(config, home = false, answered),
        )
    }
}
