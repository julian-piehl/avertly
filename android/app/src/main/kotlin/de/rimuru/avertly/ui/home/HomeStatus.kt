package de.rimuru.avertly.ui.home

import de.rimuru.avertly.data.health.Permissions
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.domain.versions.Compatibility
import de.rimuru.avertly.ui.common.CompanionHealth
import de.rimuru.avertly.ui.common.LocationAccess

/** What keeps alarms from working, in the order the status card lists it. */
enum class Problem {
    APP_TOO_OLD,
    INTEGRATION_TOO_OLD,
    COMPANION_MISSING,
    COMPANION_STOPPED,
    PUSH_SERVICE,
    COMPANION_BATTERY,
    SIGNED_OUT,
    NO_ADDRESS,
    UNREACHABLE,
    NOT_PAIRED,
    HOME_NETWORK_MISSING,
    HOME_NOT_RECOGNIZED,
    NOTIFICATIONS,
    ALARM_CHANNELS,
    ALARM_SOUND,
    FULL_SCREEN,
    BATTERY,
    LOCAL_NETWORK,
}

/**
 * No address because the only ones use http or are local and no home network is set: setting one is
 * the fix, not another address.
 */
internal fun needsHomeNetwork(choice: AddressChoice?, config: ServerConfig) =
    (choice as? AddressChoice.None)?.reason.let {
        it is NoAddress.HttpBlocked || it is NoAddress.AwayFromHome
    } && !config.hasHomeNetwork

/**
 * Worth knowing while alarms still work: shown neutral, and only without problems, except new
 * addresses from HA, which wait for a decision.
 */
enum class StatusNote {
    ADDRESS_PROPOSAL,
    NO_INTERNET,
    HA_UNREACHABLE,
    /** HA has only a local address: acknowledgements wait until the device is home again. */
    NO_WAY_BACK,
}

/** Everything the home screen's status depends on. */
data class StatusFacts(
    val companionInstalled: Boolean,
    val companion: CompanionHealth = CompanionHealth(),
    val signedIn: Boolean?,
    val config: ServerConfig,
    val choice: AddressChoice?,
    val remote: RemoteState,
    /** No contact with HA for a long time, see HomeViewModel. */
    val longUnreachable: Boolean,
    val internet: Boolean?,
    val locationAccess: LocationAccess,
    val locationOn: Boolean,
    val permissions: Permissions,
    val compatibility: Compatibility = Compatibility.COMPATIBLE,
)

/**
 * The status card: problems with alarms and a neutral note
 * (docs/technical/app/screens.md#home-screen).
 */
data class HomeStatus(val problems: List<Problem>, val note: StatusNote?) {
    companion object {
        fun of(facts: StatusFacts): HomeStatus {
            val problems = problems(facts)
            // Stays even with problems: alarms work, but automations may wait for an answer
            val wayBack =
                StatusNote.NO_WAY_BACK.takeIf { facts.signedIn == true && facts.config.noWayBack }
            val note =
                when {
                    facts.config.proposed != null -> StatusNote.ADDRESS_PROPOSAL
                    problems.isEmpty() -> note(facts) ?: wayBack
                    else -> wayBack
                }
            return HomeStatus(problems, note)
        }

        private fun problems(facts: StatusFacts) =
            with(facts) {
                buildList {
                    if (compatibility == Compatibility.APP_TOO_OLD) add(Problem.APP_TOO_OLD)
                    if (compatibility == Compatibility.INTEGRATION_TOO_OLD) {
                        add(Problem.INTEGRATION_TOO_OLD)
                    }
                    // Alarms come through the Companion app: without it nothing else matters
                    if (!companionInstalled) add(Problem.COMPANION_MISSING)
                    else if (companion.stopped) add(Problem.COMPANION_STOPPED)
                    else {
                        // Without its push service nothing reaches it, battery or not
                        if (!companion.pushServiceReady) add(Problem.PUSH_SERVICE)
                        if (!companion.batteryExempt) add(Problem.COMPANION_BATTERY)
                    }
                    if (signedIn == false) add(Problem.SIGNED_OUT)
                    // Only causes, not their consequences: without the home network, the http
                    // address is blocked and HA unreachable, but recognizing it is the one fix
                    val homeNotRecognized =
                        config.homeSsids.isNotEmpty() &&
                            !(locationAccess == LocationAccess.ALWAYS && locationOn)
                    if (signedIn == true) {
                        val none = choice as? AddressChoice.None
                        val needsHome =
                            none?.reason is NoAddress.HttpBlocked ||
                                none?.reason is NoAddress.AwayFromHome
                        // Away from home with only the local address is normal: pushes still
                        // arrive, and the note says the rest
                        val away = none?.reason is NoAddress.AwayFromHome && config.hasHomeNetwork
                        if (none != null && !(needsHome && homeNotRecognized) && !away)
                            add(Problem.NO_ADDRESS)
                        // No connection for a while is normal, e.g. on the go: pushes still arrive.
                        // Without local network access, that is the cause
                        if (
                            permissions.localNetwork &&
                                remote.error != null &&
                                choice is AddressChoice.Using &&
                                remote.error !is SetupError.NoAddress &&
                                !(remote.offline && !longUnreachable)
                        )
                            add(Problem.UNREACHABLE)
                        if (remote.paired == false) add(Problem.NOT_PAIRED)
                        if (
                            config.internalUrl != null &&
                                config.externalUrl != null &&
                                !config.hasHomeNetwork
                        )
                            add(Problem.HOME_NETWORK_MISSING)
                        if (homeNotRecognized) add(Problem.HOME_NOT_RECOGNIZED)
                    }
                    if (!permissions.notifications) add(Problem.NOTIFICATIONS)
                    if (!permissions.alarmChannels) add(Problem.ALARM_CHANNELS)
                    if (!permissions.alarmSound) add(Problem.ALARM_SOUND)
                    if (!permissions.fullScreen) add(Problem.FULL_SCREEN)
                    if (!permissions.batteryExempt) add(Problem.BATTERY)
                    if (!permissions.localNetwork) add(Problem.LOCAL_NETWORK)
                }
            }

        private fun note(facts: StatusFacts) =
            when {
                // Alarms need internet; checked again by itself once the device is back online
                facts.internet == false -> StatusNote.NO_INTERNET
                // The device cannot tell whether only its way to HA is broken or HA is down
                facts.remote.offline && !facts.longUnreachable -> StatusNote.HA_UNREACHABLE
                else -> null
            }
    }
}
