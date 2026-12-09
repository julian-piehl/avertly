package de.rimuru.avertly.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.ui.alarms.ActiveAlarmsCard
import de.rimuru.avertly.ui.alarms.AlarmsViewModel
import de.rimuru.avertly.ui.alarms.HistoryScreen
import de.rimuru.avertly.ui.alarms.RecentAlarmsCard
import de.rimuru.avertly.ui.alarms.TestAlarmControl
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.HomeNetworkEditor
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.InlineEditRow
import de.rimuru.avertly.ui.common.LocationAccess
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.PermissionChecklist
import de.rimuru.avertly.ui.common.Permissions
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.SettingsIntents
import de.rimuru.avertly.ui.common.ValueRow
import de.rimuru.avertly.ui.common.check
import de.rimuru.avertly.ui.common.rememberCompanionPackage
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.common.rememberNotificationRequest
import de.rimuru.avertly.ui.setup.SetupScreen
import de.rimuru.avertly.ui.setup.Step
import de.rimuru.avertly.ui.setup.errorText
import kotlinx.coroutines.delay

private enum class ConnectionFocus {
    ADDRESSES
}

private enum class Screen {
    MAIN,
    CONNECTION,
    RELIABILITY,
    ACCOUNT,
    ABOUT,
    DEBUG,
    LICENSES,
    HISTORY,
    SETTINGS,
}

/**
 * After setup: alarms first (status, active and recent alarms, test alarm), settings behind the
 * gear icon. Back returns to wherever a page was opened from.
 */
@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    // Back in the app: what it shows may have changed meanwhile, e.g. HA went down or came back
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    var stack by rememberSaveable { mutableStateOf(listOf(Screen.MAIN)) }
    val screen = stack.last()
    val open = { target: Screen -> stack = stack + target }
    // The alarm the history opens with, when opened from the home screen
    var historyFocus by rememberSaveable { mutableStateOf<String?>(null) }
    // Section the Connection page scrolls to when opened from a status card fix
    var focus by rememberSaveable { mutableStateOf<ConnectionFocus?>(null) }
    // A setup step reused to fix a problem that needs explanation, e.g. location or pairing
    var repair by rememberSaveable { mutableStateOf<Step?>(null) }
    repair?.let {
        SetupScreen(
            onDone = {
                repair = null
                viewModel.refresh()
            },
            repair = it,
        )
        return
    }
    val fixStep = { step: Step -> repair = step }
    val back = { stack = stack.dropLast(1) }
    BackHandler(enabled = screen != Screen.MAIN, onBack = back)
    when (screen) {
        Screen.MAIN ->
            MainPage(
                viewModel,
                fixStep,
                openHistory = {
                    historyFocus = it
                    open(Screen.HISTORY)
                },
            ) { target, section ->
                focus = section
                open(target)
            }
        Screen.SETTINGS -> SettingsPage(viewModel, back, open)
        Screen.CONNECTION -> ConnectionPage(viewModel, back, focus, fixStep)
        Screen.RELIABILITY -> ReliabilityPage(viewModel, back)
        Screen.ACCOUNT -> AccountPage(viewModel, back, fixStep)
        Screen.ABOUT -> AboutPage(viewModel, back, open = open)
        Screen.DEBUG -> DebugScreen(viewModel, back)
        Screen.LICENSES -> LicensesScreen(back)
        Screen.HISTORY -> HistoryScreen(hiltViewModel(), back, historyFocus)
    }
}

/** Something that keeps alarms from working, with its fix. */
private data class Issue(
    val title: String,
    val detail: String?,
    val fix: String?,
    val onFix: () -> Unit,
)

@Composable
private fun issues(
    viewModel: HomeViewModel,
    fixStep: (Step) -> Unit,
    openConnection: (ConnectionFocus) -> Unit,
): List<Issue> {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val longUnreachable by viewModel.longUnreachable.collectAsStateWithLifecycle()
    var permissions by remember { mutableStateOf(Permissions.read(context)) }
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    LifecycleResumeEffect(Unit) {
        permissions = Permissions.read(context)
        onPauseOrDispose {}
    }
    val notifications = rememberNotificationRequest { permissions = Permissions.read(context) }
    val fix = stringResource(R.string.fix)
    val companionMissing = rememberCompanionPackage() == null
    return buildList {
        // Alarms come through the Companion app: without it nothing else matters
        if (companionMissing) {
            add(
                Issue(
                    stringResource(R.string.issue_companion_missing),
                    stringResource(R.string.issue_companion_missing_detail),
                    stringResource(R.string.companion_install),
                ) {
                    context.startActivity(CompanionApp.storeIntent(context))
                }
            )
        }
        if (signedIn == false) {
            add(
                Issue(
                    stringResource(R.string.error_signed_out),
                    null,
                    stringResource(R.string.setup_login_button),
                ) {
                    fixStep(Step.LOGIN)
                }
            )
        }
        // Only causes, not their consequences: without the home network, the http address is
        // blocked and HA unreachable, but recognizing the home network is the one thing to fix
        val homeNotRecognized =
            config.homeSsids.isNotEmpty() &&
                !(location.access == LocationAccess.ALWAYS && location.locationOn)
        if (signedIn == true) {
            (choice as? AddressChoice.None)
                ?.takeUnless { it.reason is NoAddress.HttpBlocked && homeNotRecognized }
                ?.let {
                    add(
                        Issue(
                            stringResource(R.string.issue_no_address),
                            noAddressText(it.reason),
                            fix,
                        ) {
                            openConnection(ConnectionFocus.ADDRESSES)
                        }
                    )
                }
            // No connection for a while is normal, e.g. on the go: alarms still arrive by push
            remote.error
                ?.takeIf { choice is AddressChoice.Using && it !is SetupError.NoAddress }
                ?.takeUnless { remote.offline && !longUnreachable }
                ?.let {
                    add(
                        Issue(
                            stringResource(R.string.issue_unreachable),
                            errorText(it),
                            stringResource(R.string.retry),
                            viewModel::refresh,
                        )
                    )
                }
            if (remote.paired == false) {
                add(
                    Issue(
                        stringResource(R.string.check_paired_no),
                        null,
                        stringResource(R.string.setup_pairing_again),
                    ) {
                        fixStep(Step.PAIRING)
                    }
                )
            }
            if (
                config.internalUrl != null &&
                    config.externalUrl != null &&
                    config.homeSsids.isEmpty()
            ) {
                add(
                    Issue(stringResource(R.string.check_home_missing), null, fix) {
                        fixStep(Step.HOME_NETWORK)
                    }
                )
            }
            if (homeNotRecognized) {
                add(
                    Issue(
                        stringResource(R.string.issue_location),
                        locationText(location.access, location.locationOn),
                        fix,
                    ) {
                        fixStep(Step.HOME_NETWORK)
                    }
                )
            }
        }
        if (!permissions.notifications) {
            add(
                Issue(
                    stringResource(R.string.permission_notifications),
                    stringResource(R.string.permission_notifications_detail),
                    fix,
                    notifications,
                )
            )
        }
        if (!permissions.alarmChannels) {
            add(
                Issue(
                    stringResource(R.string.permission_alarm_channels),
                    stringResource(R.string.permission_alarm_channels_detail),
                    fix,
                ) {
                    context.startActivity(SettingsIntents.notifications(context))
                }
            )
        }
        if (!permissions.fullScreen) {
            add(
                Issue(
                    stringResource(R.string.permission_full_screen),
                    stringResource(R.string.permission_full_screen_detail),
                    fix,
                ) {
                    context.startActivity(SettingsIntents.fullScreen(context))
                }
            )
        }
        if (!permissions.batteryExempt) {
            add(
                Issue(
                    stringResource(R.string.permission_battery),
                    stringResource(R.string.permission_battery_detail),
                    fix,
                ) {
                    context.startActivity(SettingsIntents.batteryExemption(context))
                }
            )
        }
    }
}

@Composable
private fun noAddressText(reason: NoAddress) =
    stringResource(
        if (reason is NoAddress.HttpBlocked) R.string.error_http_blocked
        else R.string.error_no_address
    )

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

@Composable
private fun MainPage(
    viewModel: HomeViewModel,
    fixStep: (Step) -> Unit,
    openHistory: (String?) -> Unit,
    navigate: (Screen, ConnectionFocus?) -> Unit,
) {
    val open = { screen: Screen -> navigate(screen, null) }
    val alarms: AlarmsViewModel = hiltViewModel()
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val issues = issues(viewModel, fixStep) { navigate(Screen.CONNECTION, it) }
    val companion = rememberCompanionPackage()
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)
    LaunchedEffect(Unit) { alarms.refreshHistory() }

    Page(
        stringResource(R.string.app_name),
        null,
        actions = {
            IconButton(onClick = { open(Screen.SETTINGS) }) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
            }
        },
    ) {
        val testState by viewModel.testState.collectAsStateWithLifecycle()
        val longUnreachable by viewModel.longUnreachable.collectAsStateWithLifecycle()
        val internet by viewModel.internet.collectAsStateWithLifecycle()
        StatusCard(
            issues,
            remote.checking && signedIn == true,
            addressText(choice),
            when {
                // Alarms need internet; checked again by itself once the phone is back online
                internet == false ->
                    Issue(
                        stringResource(R.string.issue_no_internet),
                        stringResource(R.string.status_no_internet_note),
                        null,
                    ) {}
                // The phone cannot tell whether only its own way to HA is broken or HA is down
                remote.offline && !longUnreachable ->
                    Issue(
                        stringResource(R.string.issue_unreachable),
                        stringResource(R.string.status_offline_note),
                        stringResource(R.string.retry),
                        viewModel::refresh,
                    )
                else -> null
            },
        ) {
            TestAlarmControl(
                testState,
                { viewModel.testAlarm(testTitle, testText) },
                { viewModel.testAlarm(testTitle, testText, locked = true) },
                { viewModel.testLocally(testTitle, testText) },
                Modifier.fillMaxWidth(),
            )
        }
        // Leaves the app, which the arrow says; without the Companion app the status card says so
        companion?.let { installed ->
            OutlinedButton(
                onClick = {
                    context.startActivity(CompanionApp.openIntent(installed, config.serverName))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.open_home_assistant_long))
                Spacer(Modifier.size(8.dp))
                Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(18.dp))
            }
        }
        ActiveAlarmsCard(alarms)
        RecentAlarmsCard(alarms, openHistory)
    }
}

/** Connection, reliability, account and about: only needed for setup or when something is wrong. */
@Composable
private fun SettingsPage(viewModel: HomeViewModel, onBack: () -> Unit, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    var permissions by remember { mutableStateOf(Permissions.read(context)) }
    LifecycleResumeEffect(Unit) {
        permissions = Permissions.read(context)
        onPauseOrDispose {}
    }
    Page(stringResource(R.string.settings), onBack) {
        InfoCard {
            NavigationRow(
                R.drawable.ic_language,
                stringResource(R.string.section_connection),
                addressText(choice),
            ) {
                open(Screen.CONNECTION)
            }
            val missing =
                listOf(permissions.notifications, permissions.fullScreen, permissions.batteryExempt)
                    .count { !it }
            NavigationRow(
                R.drawable.ic_shield_with_heart,
                stringResource(R.string.section_reliability),
                if (missing == 0) stringResource(R.string.reliability_ok)
                else pluralStringResource(R.plurals.reliability_missing, missing),
            ) {
                open(Screen.RELIABILITY)
            }
            NavigationRow(
                R.drawable.ic_account_circle,
                stringResource(R.string.section_account),
                if (signedIn == true)
                    remote.installation?.userName
                        ?: config.haName
                        ?: stringResource(R.string.check_signed_in)
                else stringResource(R.string.account_not_signed_in),
            ) {
                open(Screen.ACCOUNT)
            }
            NavigationRow(
                R.drawable.ic_info,
                stringResource(R.string.section_about),
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
            ) {
                open(Screen.ABOUT)
            }
        }
    }
}

@Composable
private fun pluralStringResource(id: Int, count: Int) =
    androidx.compose.ui.res.pluralStringResource(id, count, count)

@Composable
private fun addressText(choice: AddressChoice?): String? =
    when (choice) {
        is AddressChoice.Using ->
            stringResource(
                when (choice.address.reason) {
                    AddressReason.HOME_WIFI -> R.string.address_reason_home
                    AddressReason.AWAY -> R.string.address_reason_away
                    AddressReason.ONLY_ADDRESS -> R.string.address_reason_only
                },
                choice.address.base,
            )
        is AddressChoice.None -> noAddressText(choice.reason)
        null -> null
    }

/** Green when alarms work, otherwise the problems with their fixes right here. */
@Composable
private fun StatusCard(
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
                            androidx.compose.ui.res.pluralStringResource(
                                R.plurals.status_issues,
                                issues.size,
                                issues.size,
                            )
                        checking -> stringResource(R.string.status_checking)
                        else -> stringResource(R.string.status_ready)
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
                if (ok && address != null)
                    Text(address, style = MaterialTheme.typography.bodyMedium)
            }
        }
        issues.forEach { CheckRow(CheckState.FAILED, it.title, it.detail, it.fix, it.onFix) }
        if (ok) note?.let { CheckRow(CheckState.UNKNOWN, it.title, it.detail, it.fix, it.onFix) }
        // Proves the status: a real alarm through HA to this phone
        test()
    }
}

@Composable
private fun ConnectionPage(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    focus: ConnectionFocus?,
    fixStep: (Step) -> Unit,
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val addresses = remember { BringIntoViewRequester() }
    var highlight by remember { mutableStateOf(focus) }
    LaunchedEffect(focus) {
        // Wait for the first layout, then scroll the section into view and highlight it briefly
        delay(FOCUS_DELAY_MS)
        when (focus) {
            ConnectionFocus.ADDRESSES -> addresses.bringIntoView()
            null -> Unit
        }
        delay(HIGHLIGHT_MS)
        highlight = null
    }
    val highlighted = MaterialTheme.colorScheme.secondaryContainer
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val ssid by viewModel.ssid.collectAsStateWithLifecycle()
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    var httpWarning by remember { mutableStateOf(false) }
    val invalid = stringResource(R.string.setup_server_invalid)
    val needOne = stringResource(R.string.address_need_one)
    fun validate(other: String?) = { text: String ->
        when {
            text.isEmpty() && other == null -> needOne
            text.isNotEmpty() && AddressPolicy.normalize(text) == null -> invalid
            else -> null
        }
    }

    Page(stringResource(R.string.section_connection), onBack) {
        InfoCard {
            CheckRow(check(signedIn == true), stringResource(R.string.check_signed_in))
            CheckRow(
                if (choice is AddressChoice.Using) CheckState.OK else CheckState.FAILED,
                stringResource(R.string.check_address),
                addressText(choice),
            )
            CheckRow(
                when {
                    remote.checking -> CheckState.RUNNING
                    remote.paired == true -> CheckState.OK
                    remote.error != null -> CheckState.UNKNOWN
                    else -> CheckState.FAILED
                },
                stringResource(R.string.check_paired),
                remote.error?.let { errorText(it) }
                    ?: stringResource(R.string.check_paired_no).takeIf { remote.paired == false },
                when {
                    remote.error != null -> stringResource(R.string.retry)
                    remote.paired == false -> stringResource(R.string.setup_pairing_again)
                    else -> null
                },
            ) {
                if (remote.error != null) viewModel.refresh() else fixStep(Step.PAIRING)
            }
        }

        SectionTitle(stringResource(R.string.section_addresses))
        InfoCard(
            Modifier.bringIntoViewRequester(addresses),
            highlighted.takeIf { highlight == ConnectionFocus.ADDRESSES },
        ) {
            InlineEditRow(
                stringResource(R.string.address_internal),
                config.internalUrl,
                stringResource(R.string.not_set),
                { viewModel.setInternalUrl(AddressPolicy.normalize(it)) },
                KeyboardType.Uri,
                validate(config.externalUrl),
            )
            InlineEditRow(
                stringResource(R.string.address_external),
                config.externalUrl,
                stringResource(R.string.not_set),
                { viewModel.setExternalUrl(AddressPolicy.normalize(it)) },
                KeyboardType.Uri,
                validate(config.internalUrl),
            )
            Text(
                stringResource(
                    if (config.manual) R.string.addresses_manual else R.string.addresses_synced
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (config.manual) {
                OutlinedButton(onClick = viewModel::useHaAddresses) {
                    Text(stringResource(R.string.addresses_use_ha))
                }
            }
        }

        SectionTitle(stringResource(R.string.address_home_network))
        InfoCard {
            Text(
                stringResource(R.string.home_network_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HomeNetworkEditor(
                config.homeSsids,
                ssid,
                viewModel::addHomeNetwork,
                viewModel::removeHomeNetwork,
            )
        }
        if (config.homeSsids.isNotEmpty()) {
            InfoCard { LocationRows(location) }
        }

        SectionTitle(stringResource(R.string.section_security))
        InfoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.http_always))
                    Text(
                        stringResource(R.string.http_always_detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = config.allowHttpAlways,
                    onCheckedChange = {
                        if (it) httpWarning = true else viewModel.setAllowHttpAlways(false)
                    },
                )
            }
        }

        SectionTitle(stringResource(R.string.section_advanced))
        InfoCard {
            // Empty falls back to HA's own name
            InlineEditRow(
                stringResource(R.string.companion_server_name),
                config.companionServerName,
                config.haName ?: stringResource(R.string.not_set),
                viewModel::setCompanionServerName,
            )
            Text(
                stringResource(R.string.companion_server_name_detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (httpWarning) {
        ConfirmDialog(R.string.http_always, R.string.http_always_warning, { httpWarning = false }) {
            viewModel.setAllowHttpAlways(true)
            httpWarning = false
        }
    }
}

@Composable
private fun ReliabilityPage(viewModel: HomeViewModel, onBack: () -> Unit) {
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)
    Page(stringResource(R.string.section_reliability), onBack) {
        Text(
            stringResource(R.string.setup_permissions_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InfoCard { PermissionChecklist() }
        OutlinedButton(
            onClick = { viewModel.testLocally(testTitle, testText) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.test_alarm_local))
        }
        Text(
            stringResource(R.string.test_alarm_local_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountPage(viewModel: HomeViewModel, onBack: () -> Unit, fixStep: (Step) -> Unit) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val companion = remember { CompanionApp.installedPackage(context) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val installation = remote.installation
    Page(stringResource(R.string.section_account), onBack) {
        InfoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val picture by viewModel.picture.collectAsStateWithLifecycle()
                picture?.let {
                    androidx.compose.foundation.Image(
                        it.asImageBitmap(),
                        null,
                        Modifier.size(56.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                }
                    ?: Icon(
                        painterResource(R.drawable.ic_account_circle),
                        null,
                        Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(
                        when {
                            signedIn != true -> stringResource(R.string.account_not_signed_in)
                            else ->
                                installation?.userName ?: stringResource(R.string.check_signed_in)
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    config.haName?.let {
                        Text(
                            stringResource(R.string.account_on_server, it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (signedIn == true && companion != null) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            CompanionApp.openIntent(companion, config.serverName, "/profile")
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.account_profile))
                }
            }
            if (signedIn == false) {
                CheckRow(
                    CheckState.FAILED,
                    stringResource(R.string.check_signed_in),
                    null,
                    stringResource(R.string.setup_login_button),
                ) {
                    fixStep(Step.LOGIN)
                }
            }
        }
        if (signedIn == true) {
            InfoCard {
                ValueRow(
                    stringResource(R.string.account_companion_device),
                    installation?.companionDeviceName
                        ?: when {
                            remote.checking -> stringResource(R.string.status_checking)
                            remote.paired == false -> stringResource(R.string.check_paired_no)
                            else -> "-"
                        },
                )
                ValueRow(stringResource(R.string.account_this_phone), installation?.name ?: "-")
            }
        }
        Text(
            stringResource(R.string.sign_out_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painterResource(R.drawable.ic_logout),
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.sign_out), color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirmSignOut) {
        ConfirmDialog(R.string.sign_out, R.string.sign_out_text, { confirmSignOut = false }) {
            viewModel.signOut()
            confirmSignOut = false
        }
    }
}

@Composable
private fun AboutPage(viewModel: HomeViewModel, onBack: () -> Unit, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val debugMode by viewModel.debugMode.collectAsStateWithLifecycle()
    var taps by remember { mutableIntStateOf(0) }
    Page(stringResource(R.string.section_about), onBack) {
        InfoCard {
            // Tapping the version seven times unlocks debug mode, like Android's developer options
            ValueRow(stringResource(R.string.about_version), BuildConfig.VERSION_NAME) {
                if (!debugMode && ++taps >= UNLOCK_TAPS) {
                    viewModel.setDebugMode(true)
                    Toast.makeText(context, R.string.debug_enabled, Toast.LENGTH_SHORT).show()
                }
            }
            if (debugMode) {
                HorizontalDivider()
                NavigationRow(
                    R.drawable.ic_bug_report,
                    stringResource(R.string.debug_title),
                    stringResource(R.string.debug_text),
                ) {
                    open(Screen.DEBUG)
                }
            }
        }
        InfoCard {
            NavigationRow(
                R.drawable.ic_code,
                stringResource(R.string.about_source),
                BuildConfig.SOURCE_URL.substringAfter("://"),
            ) {
                openUrl(context, BuildConfig.SOURCE_URL)
            }
            HorizontalDivider()
            NavigationRow(R.drawable.ic_license, stringResource(R.string.about_license), GPL_NAME) {
                openUrl(context, "${BuildConfig.SOURCE_URL}/blob/HEAD/LICENSE")
            }
            HorizontalDivider()
            NavigationRow(
                R.drawable.ic_info,
                stringResource(R.string.about_libraries),
                stringResource(R.string.about_libraries_text),
            ) {
                open(Screen.LICENSES)
            }
        }
        // The GPL's "Appropriate Legal Notices": copyright, no warranty, the license
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.about_license_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri())
        )
    } catch (_: android.content.ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show()
    }
}

private const val GPL_NAME = "GNU GPL v3"

private const val UNLOCK_TAPS = 7
private const val FOCUS_DELAY_MS = 150L
private const val HIGHLIGHT_MS = 1500L

@Composable
private fun ConfirmDialog(title: Int, text: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(text)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.ok)) } },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
