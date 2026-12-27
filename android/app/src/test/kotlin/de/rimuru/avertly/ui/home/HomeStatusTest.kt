package de.rimuru.avertly.ui.home

import de.rimuru.avertly.data.health.Permissions
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.protocol.Installation
import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSetting
import de.rimuru.avertly.data.server.HaAddresses
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.domain.versions.Compatibility
import de.rimuru.avertly.ui.common.CompanionHealth
import de.rimuru.avertly.ui.common.LocationAccess
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the status card says, honestly and only causes: docs/technical/app/screens.md#home-screen.
 */
class HomeStatusTest {
    private val ready =
        StatusFacts(
            companionInstalled = true,
            signedIn = true,
            config = ServerConfig(external = AddressSetting(ha = "https://ha.example.org")),
            choice = AddressChoice.Using(Address("https://ha.example.org", AddressReason.AWAY)),
            remote =
                RemoteState(
                    checking = false,
                    installation = Installation("id", "Pixel 9", paired = true),
                ),
            longUnreachable = false,
            internet = true,
            locationAccess = LocationAccess.ALWAYS,
            locationOn = true,
            permissions =
                Permissions(notifications = true, fullScreen = true, batteryExempt = true),
        )

    private val offline = ready.remote.copy(error = SetupError.Network(IOException("timeout")))

    private fun status(facts: StatusFacts) = HomeStatus.of(facts)

    @Test
    fun `all set, no problems and no note`() {
        assertEquals(HomeStatus(emptyList(), null), status(ready))
    }

    @Test
    fun `HA out of reach for a while is a note, not a problem`() {
        assertEquals(
            HomeStatus(emptyList(), StatusNote.HA_UNREACHABLE),
            status(ready.copy(remote = offline)),
        )
    }

    @Test
    fun `HA out of reach for a long time is a problem`() {
        assertEquals(
            HomeStatus(listOf(Problem.UNREACHABLE), null),
            status(ready.copy(remote = offline, longUnreachable = true)),
        )
    }

    @Test
    fun `blocked local network access is the problem, not HA out of reach`() {
        val blocked = ready.permissions.copy(localNetwork = false)
        assertEquals(
            HomeStatus(listOf(Problem.LOCAL_NETWORK), null),
            status(ready.copy(remote = offline, longUnreachable = true, permissions = blocked)),
        )
    }

    @Test
    fun `without internet that is the note, not HA`() {
        assertEquals(
            HomeStatus(emptyList(), StatusNote.NO_INTERNET),
            status(ready.copy(remote = offline, internet = false)),
        )
    }

    @Test
    fun `pairing is only a problem once HA said so`() {
        assertEquals(emptyList<Problem>(), status(ready.copy(remote = offline)).problems)
        assertEquals(emptyList<Problem>(), status(ready.copy(remote = RemoteState())).problems)
        assertEquals(
            listOf(Problem.NOT_PAIRED),
            status(
                    ready.copy(
                        remote =
                            ready.remote.copy(
                                installation = Installation("id", "Pixel 9", paired = false)
                            )
                    )
                )
                .problems,
        )
    }

    @Test
    fun `an unrecognized home network is named as the cause, not the blocked address`() {
        val facts =
            ready.copy(
                config =
                    ready.config.copy(
                        internal = AddressSetting(ha = "http://192.168.1.2:8123"),
                        homeSsids = setOf("Home"),
                    ),
                choice = AddressChoice.None(NoAddress.HttpBlocked),
                locationAccess = LocationAccess.WHILE_IN_USE,
            )
        assertEquals(listOf(Problem.HOME_NOT_RECOGNIZED), status(facts).problems)
    }

    @Test
    fun `both addresses without a home network ask for one`() {
        val facts =
            ready.copy(
                config =
                    ready.config.copy(internal = AddressSetting(ha = "http://192.168.1.2:8123"))
            )
        assertEquals(listOf(Problem.HOME_NETWORK_MISSING), status(facts).problems)
    }

    @Test
    fun `Ethernet or VPN alone is a home network, without location access`() {
        val both = ready.config.copy(internal = AddressSetting(ha = "http://192.168.1.2:8123"))
        for (config in listOf(both.copy(homeEthernet = true), both.copy(homeVpn = true))) {
            val facts = ready.copy(config = config, locationAccess = LocationAccess.NONE)
            assertEquals(emptyList<Problem>(), status(facts).problems)
        }
    }

    @Test
    fun `signed out hides what depends on the login`() {
        val facts =
            ready.copy(
                signedIn = false,
                choice = AddressChoice.None(NoAddress.NotConfigured),
                remote = offline,
            )
        assertEquals(listOf(Problem.SIGNED_OUT), status(facts).problems)
    }

    @Test
    fun `a force-stopped Companion app is a problem, a missing one only as missing`() {
        assertEquals(
            listOf(Problem.COMPANION_STOPPED),
            status(ready.copy(companion = CompanionHealth(stopped = true))).problems,
        )
        assertEquals(
            listOf(Problem.COMPANION_MISSING),
            status(
                    ready.copy(
                        companionInstalled = false,
                        companion = CompanionHealth(stopped = true),
                    )
                )
                .problems,
        )
    }

    @Test
    fun `a Companion app held back by battery saving or without its push service is a problem`() {
        assertEquals(
            listOf(Problem.PUSH_SERVICE, Problem.COMPANION_BATTERY),
            status(
                    ready.copy(
                        companion = CompanionHealth(batteryExempt = false, pushServiceReady = false)
                    )
                )
                .problems,
        )
    }

    @Test
    fun `a stopped Companion app hides what it would need once running`() {
        assertEquals(
            listOf(Problem.COMPANION_STOPPED),
            status(
                    ready.copy(
                        companion =
                            CompanionHealth(
                                stopped = true,
                                batteryExempt = false,
                                pushServiceReady = false,
                            )
                    )
                )
                .problems,
        )
    }

    @Test
    fun `every missing permission is listed, the Companion app first`() {
        val facts =
            ready.copy(
                companionInstalled = false,
                permissions =
                    Permissions(
                        notifications = false,
                        fullScreen = false,
                        batteryExempt = false,
                        alarmChannels = false,
                        alarmSound = false,
                    ),
            )
        assertEquals(
            listOf(
                Problem.COMPANION_MISSING,
                Problem.NOTIFICATIONS,
                Problem.ALARM_CHANNELS,
                Problem.ALARM_SOUND,
                Problem.FULL_SCREEN,
                Problem.BATTERY,
            ),
            status(facts).problems,
        )
    }

    @Test
    fun `new addresses from HA stay a note until decided, also next to problems`() {
        val proposed =
            ready.config.copy(proposed = HaAddresses(external = "https://new.example.org"))
        val facts =
            ready.copy(
                config = proposed,
                permissions = ready.permissions.copy(batteryExempt = false),
            )
        assertEquals(
            HomeStatus(listOf(Problem.BATTERY), StatusNote.ADDRESS_PROPOSAL),
            status(facts),
        )
    }

    @Test
    fun `a problem hides the note`() {
        val facts =
            ready.copy(
                remote = offline,
                internet = false,
                permissions = ready.permissions.copy(batteryExempt = false),
            )
        assertEquals(HomeStatus(listOf(Problem.BATTERY), null), status(facts))
    }

    @Test
    fun `an http address without a home network needs the home network, not another address`() {
        val blocked = AddressChoice.None(NoAddress.HttpBlocked)
        val local = ServerConfig(internal = AddressSetting(ha = "http://192.168.1.2:8123"))

        assertTrue(needsHomeNetwork(blocked, local))
        assertFalse(needsHomeNetwork(blocked, local.copy(homeSsids = setOf("Home"))))
    }

    @Test
    fun `only a local address without a home network needs the home network`() {
        val away = AddressChoice.None(NoAddress.AwayFromHome)
        val local = ServerConfig(internal = AddressSetting(ha = "https://homeassistant.local:8123"))

        assertTrue(needsHomeNetwork(away, local))
        val facts = ready.copy(config = local, choice = away)
        assertEquals(listOf(Problem.NO_ADDRESS), status(facts).problems)
    }

    @Test
    fun `only a local address is a lasting note, since nothing gets back on the go`() {
        val local =
            ServerConfig(
                internal = AddressSetting(ha = "https://homeassistant.local:8123"),
                homeSsids = setOf("Home"),
            )
        // Away from home that is no problem, pushes still arrive
        val away = ready.copy(config = local, choice = AddressChoice.None(NoAddress.AwayFromHome))
        assertEquals(HomeStatus(emptyList(), StatusNote.NO_WAY_BACK), status(away))
        val home =
            ready.copy(
                config = local,
                choice =
                    AddressChoice.Using(
                        Address("https://homeassistant.local:8123", AddressReason.ONLY_ADDRESS)
                    ),
            )
        assertEquals(HomeStatus(emptyList(), StatusNote.NO_WAY_BACK), status(home))
        // It stays next to problems, unlike the other notes
        val withProblem =
            status(home.copy(permissions = home.permissions.copy(notifications = false)))
        assertEquals(StatusNote.NO_WAY_BACK, withProblem.note)
        // Home Assistant Link is a way back too
        val linked = home.copy(config = local.copy(linkUrl = "https://abc.ui.nabu.casa"))
        assertEquals(null, status(linked).note)
    }

    @Test
    fun `an app or integration too old for the other is a problem, an update is not`() {
        assertEquals(
            listOf(Problem.APP_TOO_OLD),
            status(ready.copy(compatibility = Compatibility.APP_TOO_OLD)).problems,
        )
        assertEquals(
            listOf(Problem.INTEGRATION_TOO_OLD),
            status(ready.copy(compatibility = Compatibility.INTEGRATION_TOO_OLD)).problems,
        )
        assertEquals(
            HomeStatus(emptyList(), null),
            status(ready.copy(compatibility = Compatibility.UPDATE_AVAILABLE)),
        )
    }
}
