package de.rimuru.avertly.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.installation.Releases
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.ui.common.CHECK_ROW_INDENT
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.LocationAccess
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.PermissionFix
import de.rimuru.avertly.ui.common.Sheet
import de.rimuru.avertly.ui.common.openUrl
import de.rimuru.avertly.ui.common.rememberCompanionHealth
import de.rimuru.avertly.ui.common.rememberCompanionPackage
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.common.rememberPermissionFix
import de.rimuru.avertly.ui.common.rememberPermissions
import de.rimuru.avertly.ui.setup.Step
import de.rimuru.avertly.ui.setup.errorText

/** Something that keeps alarms from working, with its fix. */
internal data class Issue(
    val title: String,
    val detail: String?,
    val fix: String?,
    /** The fix opens another app or a web page. */
    val opensElsewhere: Boolean = false,
    val onFix: () -> Unit,
)

/** The status card's problems and note as texts with their fixes; see [HomeStatus]. */
@Composable
internal fun status(
    viewModel: HomeViewModel,
    fixStep: (Step) -> Unit,
    navigate: (Screen, ConnectionFocus?) -> Unit,
): Pair<List<Issue>, Issue?> {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val longUnreachable by viewModel.longUnreachable.collectAsStateWithLifecycle()
    val internet by viewModel.internet.collectAsStateWithLifecycle()
    val compatibility by viewModel.compatibility.collectAsStateWithLifecycle()
    val haVersion = remote.installation?.integrationVersion
    val permissions = rememberPermissions(AddressPolicy.needsLocalNetwork(config))
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    val fixIt = rememberPermissionFix(permissions)
    var locationSheet by rememberSaveable { mutableStateOf(false) }
    val fix = stringResource(R.string.fix)
    val status =
        HomeStatus.of(
            StatusFacts(
                companionInstalled = rememberCompanionPackage() != null,
                companion = rememberCompanionHealth(),
                signedIn = signedIn,
                config = config,
                choice = choice,
                remote = remote,
                longUnreachable = longUnreachable,
                internet = internet,
                locationAccess = location.access,
                locationOn = location.locationOn,
                permissions = permissions.current,
                compatibility = compatibility,
            )
        )
    val homeUnknown = Problem.HOME_NOT_RECOGNIZED in status.problems
    // Just the location rows, the only thing missing; closes once home can be recognized
    LaunchedEffect(homeUnknown) { if (!homeUnknown) locationSheet = false }
    if (locationSheet && homeUnknown) {
        Sheet(
            stringResource(R.string.issue_location),
            locationText(location.access, location.locationOn),
            stringResource(R.string.later),
            { locationSheet = false },
        ) {
            LocationRows(location)
        }
    }
    val issues =
        status.problems.map { problem ->
            when (problem) {
                Problem.APP_TOO_OLD ->
                    Issue(
                        stringResource(R.string.issue_app_too_old),
                        stringResource(R.string.issue_app_too_old_detail),
                        haVersion?.let { stringResource(R.string.update_release_page) },
                        opensElsewhere = true,
                    ) {
                        haVersion?.let { openUrl(context, Releases.page(it)) }
                    }
                Problem.INTEGRATION_TOO_OLD ->
                    Issue(
                        stringResource(R.string.issue_integration_too_old),
                        stringResource(R.string.issue_integration_too_old_detail),
                        null,
                    ) {}
                Problem.COMPANION_MISSING ->
                    Issue(
                        stringResource(R.string.issue_companion_missing),
                        stringResource(R.string.issue_companion_missing_detail),
                        stringResource(R.string.companion_install),
                        opensElsewhere = true,
                    ) {
                        context.startActivity(CompanionApp.storeIntent(context))
                    }
                Problem.COMPANION_STOPPED ->
                    Issue(
                        stringResource(R.string.issue_companion_stopped),
                        stringResource(R.string.issue_companion_stopped_detail),
                        stringResource(R.string.companion_open),
                        opensElsewhere = true,
                    ) {
                        CompanionApp.launchIntent(context)?.let(context::startActivity)
                    }
                Problem.PUSH_SERVICE ->
                    Issue(
                        stringResource(R.string.issue_push_service),
                        stringResource(R.string.issue_push_service_detail),
                        stringResource(R.string.push_service_settings),
                    ) {
                        context.startActivity(CompanionApp.pushServiceSettingsIntent())
                    }
                Problem.COMPANION_BATTERY ->
                    Issue(
                        stringResource(R.string.issue_companion_battery),
                        stringResource(R.string.issue_companion_battery_detail),
                        stringResource(R.string.companion_settings),
                    ) {
                        CompanionApp.settingsIntent(context)?.let(context::startActivity)
                    }
                Problem.SIGNED_OUT ->
                    Issue(
                        stringResource(R.string.error_signed_out),
                        null,
                        stringResource(R.string.setup_login_button),
                    ) {
                        fixStep(Step.LOGIN)
                    }
                Problem.NO_ADDRESS ->
                    Issue(
                        stringResource(R.string.issue_no_address),
                        (choice as? AddressChoice.None)?.let {
                            when {
                                !needsHomeNetwork(choice, config) -> noAddressText(it.reason)
                                it.reason is NoAddress.AwayFromHome ->
                                    stringResource(R.string.error_local_no_home_network)
                                else -> stringResource(R.string.error_http_no_home_network)
                            }
                        },
                        fix,
                    ) {
                        if (needsHomeNetwork(choice, config)) {
                            navigate(Screen.HOME_NETWORK, null)
                        } else {
                            navigate(Screen.CONNECTION, ConnectionFocus.ADDRESSES)
                        }
                    }
                Problem.UNREACHABLE ->
                    Issue(
                        stringResource(R.string.issue_unreachable),
                        remote.error?.let { errorText(it) },
                        stringResource(R.string.retry),
                        onFix = viewModel::refresh,
                    )
                Problem.NOT_PAIRED ->
                    Issue(
                        stringResource(R.string.check_paired_no),
                        null,
                        stringResource(R.string.setup_pairing_again),
                    ) {
                        fixStep(Step.PAIRING)
                    }
                Problem.HOME_NETWORK_MISSING ->
                    // The page, not setup: the rest is already set up
                    Issue(stringResource(R.string.check_home_missing), null, fix) {
                        navigate(Screen.HOME_NETWORK, null)
                    }
                Problem.HOME_NOT_RECOGNIZED ->
                    Issue(
                        stringResource(R.string.issue_location),
                        locationText(location.access, location.locationOn),
                        fix,
                    ) {
                        locationSheet = true
                    }
                Problem.NOTIFICATIONS ->
                    Issue(
                        stringResource(R.string.permission_notifications),
                        stringResource(R.string.permission_notifications_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.NOTIFICATIONS)
                    }
                Problem.ALARM_CHANNELS ->
                    Issue(
                        stringResource(R.string.permission_alarm_channels),
                        stringResource(R.string.permission_alarm_channels_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.ALARM_CHANNELS)
                    }
                Problem.ALARM_SOUND ->
                    Issue(
                        stringResource(R.string.permission_alarm_sound_off),
                        stringResource(R.string.permission_alarm_sound_off_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.ALARM_SOUND)
                    }
                Problem.FULL_SCREEN ->
                    Issue(
                        stringResource(R.string.permission_full_screen),
                        stringResource(R.string.permission_full_screen_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.FULL_SCREEN)
                    }
                Problem.BATTERY ->
                    Issue(
                        stringResource(R.string.permission_battery),
                        stringResource(R.string.permission_battery_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.BATTERY)
                    }
                Problem.LOCAL_NETWORK ->
                    Issue(
                        stringResource(R.string.permission_local_network_off),
                        stringResource(R.string.permission_local_network_off_detail),
                        fix,
                    ) {
                        fixIt(PermissionFix.LOCAL_NETWORK)
                    }
            }
        }
    val note =
        when (status.note) {
            StatusNote.ADDRESS_PROPOSAL ->
                Issue(
                    stringResource(R.string.address_proposal_title),
                    stringResource(R.string.address_proposal_notification),
                    stringResource(R.string.address_proposal_check),
                    onFix = viewModel::openAddressProposal,
                )
            StatusNote.NO_INTERNET ->
                Issue(
                    stringResource(R.string.issue_no_internet),
                    stringResource(R.string.status_no_internet_note),
                    null,
                ) {}
            StatusNote.HA_UNREACHABLE ->
                Issue(
                    stringResource(R.string.issue_unreachable),
                    stringResource(R.string.status_offline_note),
                    stringResource(R.string.retry),
                    onFix = viewModel::refresh,
                )
            StatusNote.NO_WAY_BACK ->
                Issue(
                    stringResource(R.string.status_no_way_back),
                    stringResource(R.string.status_no_way_back_note),
                    stringResource(R.string.status_no_way_back_fix),
                ) {
                    navigate(Screen.CONNECTION, ConnectionFocus.ADDRESSES)
                }
            null -> null
        }
    return issues to note
}

@Composable
private fun IssueRow(issue: Issue, state: CheckState) =
    CheckRow(state, issue.title, issue.detail, issue.fix, issue.opensElsewhere, issue.onFix)

@Composable
private fun locationText(access: LocationAccess, locationOn: Boolean) =
    stringResource(
        when {
            !locationOn -> R.string.location_off
            access == LocationAccess.WHILE_IN_USE -> R.string.location_while_in_use
            access == LocationAccess.APPROXIMATE -> R.string.location_precise_approximate
            else -> R.string.location_missing
        }
    )

/** Green when alarms work, otherwise the problems with their fixes right here. */
@Composable
internal fun StatusCard(
    issues: List<Issue>,
    checking: Boolean,
    address: String?,
    /** Worth knowing, but alarms still work: shown neutral, not as a problem. */
    note: Issue?,
    test: @Composable () -> Unit,
) {
    val ok = issues.isEmpty()
    InfoCard(
        color =
            if (ok) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.errorContainer
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(if (ok) R.drawable.ic_check_circle else R.drawable.ic_error),
                null,
                Modifier.size(40.dp),
                tint =
                    if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Column(Modifier.padding(start = 16.dp)) {
                Text(
                    when {
                        !ok ->
                            pluralStringResource(R.plurals.status_issues, issues.size, issues.size)
                        checking -> stringResource(R.string.status_checking)
                        else -> stringResource(R.string.status_ready)
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
                if (ok && address != null)
                    Text(address, style = MaterialTheme.typography.bodyMedium)
            }
        }
        // The first problem is often the cause of the others, so the rest wait behind a tap
        var expanded by rememberSaveable { mutableStateOf(false) }
        val shown = if (expanded) issues else issues.take(1)
        shown.forEach { IssueRow(it, CheckState.FAILED) }
        if (issues.size > 1) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (expanded) stringResource(R.string.status_fewer_problems)
                    else
                        pluralStringResource(
                            R.plurals.status_more_problems,
                            issues.size - 1,
                            issues.size - 1,
                        ),
                    Modifier.weight(1f).padding(start = CHECK_ROW_INDENT),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    null,
                    Modifier.rotate(if (expanded) -90f else 90f),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        note?.let { IssueRow(it, CheckState.UNKNOWN) }
        // Proves the status: a real alarm through HA to this device
        test()
    }
}
