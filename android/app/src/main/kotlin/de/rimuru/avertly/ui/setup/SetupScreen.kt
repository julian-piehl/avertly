package de.rimuru.avertly.ui.setup

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.ui.alarms.TestAlarmControl
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.HomeNetworkEditor
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.LocationAccess
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.PermissionChecklist
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress
import de.rimuru.avertly.ui.common.rememberCompanionPackage
import de.rimuru.avertly.ui.common.rememberLocationRequest
import kotlinx.coroutines.delay

private val COUNTED = Step.SERVER.ordinal..Step.TEST.ordinal

private fun Step.progress() =
    StepProgress(ordinal - Step.SERVER.ordinal + 1, COUNTED.last - COUNTED.first + 1)

@Composable
/**
 * The setup, or with [repair] a single step of it opened from the main page to fix a problem: no
 * progress, and back or success return to the main page via [onDone].
 */
fun SetupScreen(
    onDone: () -> Unit,
    repair: Step? = null,
    viewModel: SetupViewModel = hiltViewModel(key = repair?.let { "repair_$it" } ?: "setup"),
) {
    LaunchedEffect(repair) { viewModel.start(repair) }
    LaunchedEffect(viewModel) { viewModel.receiveLogins() }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(ui.finished) { if (ui.finished) onDone() }
    val step = ui.step ?: return
    val context = LocalContext.current
    // Back only within the steps before the login; afterwards the state lives in HA
    val back: (() -> Unit)? =
        when {
            repair != null -> onDone
            step == Step.COMPANION -> {
                { viewModel.go(Step.WELCOME) }
            }
            step.ordinal in Step.SERVER.ordinal..Step.LOGIN.ordinal -> {
                {
                    val previous = Step.entries[step.ordinal - 1]
                    viewModel.go(
                        if (previous == Step.COMPANION && companionInstalled(context)) Step.WELCOME
                        else previous
                    )
                }
            }
            else -> null
        }
    BackHandler(enabled = back != null) { back?.invoke() }
    val progress = step.progress().takeIf { repair == null }
    when (step) {
        Step.WELCOME -> Welcome(viewModel)
        Step.COMPANION -> Companion(viewModel, back)
        Step.SERVER -> Server(ui, viewModel, progress, back)
        Step.HOME_NETWORK -> HomeNetwork(viewModel, progress, back, repair != null, onDone)
        Step.LOGIN -> Login(ui, viewModel, progress, back)
        Step.ADDRESSES -> Addresses(viewModel, progress)
        Step.PAIRING -> Pairing(ui.pairing, viewModel, progress, back)
        Step.PERMISSIONS ->
            StepLayout(
                R.drawable.ic_shield_with_heart,
                stringResource(R.string.setup_permissions_title),
                stringResource(R.string.setup_permissions_text),
                stringResource(R.string.next),
                { viewModel.go(Step.TEST) },
                progress = progress,
            ) {
                InfoCard { PermissionChecklist() }
            }
        Step.TEST -> {
            val title = stringResource(R.string.test_alarm_title)
            val text = stringResource(R.string.test_alarm_text)
            StepLayout(
                R.drawable.ic_celebration,
                stringResource(R.string.setup_test_title),
                stringResource(R.string.setup_test_text),
                stringResource(R.string.finish),
                {
                    viewModel.finish()
                    onDone()
                },
                progress = progress,
            ) {
                val testState by viewModel.testState.collectAsStateWithLifecycle()
                TestAlarmControl(
                    testState,
                    { viewModel.testAlarm(title, text) },
                    { viewModel.testAlarm(title, text, locked = true) },
                    { viewModel.testLocally(title, text) },
                    Modifier.fillMaxWidth(),
                    Alignment.CenterHorizontally,
                )
            }
        }
    }
}

private fun companionInstalled(context: Context) = CompanionApp.installedPackage(context) != null

/** Alarms come through the Companion app: without it nothing can work, so it comes first. */
@Composable
private fun Companion(viewModel: SetupViewModel, back: (() -> Unit)?) {
    val context = LocalContext.current
    val installed = rememberCompanionPackage() != null
    StepLayout(
        R.drawable.ic_home,
        stringResource(R.string.setup_companion_title),
        stringResource(R.string.setup_companion_text),
        stringResource(R.string.next),
        { viewModel.go(Step.SERVER) },
        primaryEnabled = installed,
        onBack = back,
    ) {
        if (installed) {
            CheckRow(CheckState.OK, stringResource(R.string.setup_companion_installed))
        } else {
            FilledTonalButton(
                onClick = { context.startActivity(CompanionApp.storeIntent(context)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.companion_install))
            }
        }
    }
}

@Composable
private fun Welcome(viewModel: SetupViewModel) {
    val context = LocalContext.current
    StepLayout(
        R.drawable.ic_alarm,
        stringResource(R.string.setup_welcome_title),
        stringResource(R.string.setup_welcome_text),
        stringResource(R.string.setup_welcome_start),
        { viewModel.go(if (companionInstalled(context)) Step.SERVER else Step.COMPANION) },
    ) {
        InfoCard {
            listOf(
                    R.string.welcome_point_lock,
                    R.string.welcome_point_silent,
                    R.string.welcome_point_private,
                )
                .forEach {
                    CheckRow(CheckState.OK, stringResource(it))
                }
        }
    }
}

@Composable
private fun Server(
    ui: SetupUi,
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
) {
    var input by remember { mutableStateOf("http://homeassistant.local:8123") }
    val valid = AddressPolicy.normalize(input) != null
    StepLayout(
        R.drawable.ic_dns,
        stringResource(R.string.setup_server_title),
        stringResource(R.string.setup_server_text),
        stringResource(R.string.setup_server_connect),
        { viewModel.submitServer(input) },
        progress = progress,
        onBack = back,
        primaryEnabled = valid && !ui.busy,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text(stringResource(R.string.setup_server_label)) },
            singleLine = true,
            isError = !valid || (ui.connection != null && ui.connection != ConnectionResult.OK),
            supportingText = {
                val error =
                    when {
                        !valid -> R.string.setup_server_invalid
                        ui.connection == ConnectionResult.UNREACHABLE ->
                            R.string.setup_server_unreachable
                        ui.connection == ConnectionResult.CERTIFICATE ->
                            R.string.setup_server_certificate
                        ui.connection == ConnectionResult.NO_INTEGRATION ->
                            R.string.setup_server_no_integration
                        else -> null
                    }
                error?.let { Text(stringResource(it)) }
            },
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions =
                KeyboardActions(onGo = { if (valid && !ui.busy) viewModel.submitServer(input) }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (ui.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.setup_server_testing),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeNetwork(
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
    repair: Boolean,
    onDone: () -> Unit,
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val ssid by viewModel.ssid.collectAsStateWithLifecycle()
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    var httpWarning by remember { mutableStateOf(false) }
    val http = listOfNotNull(config.internalUrl, config.externalUrl).any(AddressPolicy::isHttp)
    val done =
        config.homeSsids.isNotEmpty() &&
            location.access == LocationAccess.ALWAYS &&
            location.locationOn
    StepLayout(
        R.drawable.ic_wifi,
        stringResource(R.string.setup_home_title),
        stringResource(
            if (http) R.string.setup_home_text_required else R.string.setup_home_text_optional
        ),
        stringResource(if (repair) R.string.finish else R.string.next),
        { if (repair) onDone() else viewModel.go(Step.LOGIN) },
        progress = progress,
        onBack = back,
        primaryEnabled = done,
        secondary =
            when {
                http -> stringResource(R.string.setup_home_without)
                repair -> null
                else -> stringResource(R.string.later)
            },
        onSecondary = { if (http) httpWarning = true else viewModel.continueWithoutHomeNetwork() },
    ) {
        InfoCard { LocationRows(location) }
        InfoCard {
            Text(
                stringResource(R.string.setup_home_networks),
                style = MaterialTheme.typography.titleMedium,
            )
            HomeNetworkEditor(
                config.homeSsids,
                ssid,
                viewModel::addHomeNetwork,
                viewModel::removeHomeNetwork,
            )
        }
    }
    if (httpWarning) {
        AlertDialog(
            onDismissRequest = { httpWarning = false },
            title = { Text(stringResource(R.string.http_always)) },
            text = { Text(stringResource(R.string.http_always_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        httpWarning = false
                        viewModel.continueWithoutHomeNetwork()
                    }
                ) {
                    Text(stringResource(R.string.http_always_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { httpWarning = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun Login(
    ui: SetupUi,
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
) {
    val context = LocalContext.current
    StepLayout(
        R.drawable.ic_login,
        stringResource(R.string.setup_login_title),
        stringResource(R.string.setup_login_text),
        stringResource(R.string.setup_login_button),
        {
            viewModel.loginUrl()?.let {
                CustomTabsIntent.Builder().build().launchUrl(context, it.toUri())
            }
        },
        progress = progress,
        onBack = back,
        primaryEnabled = !ui.busy,
    ) {
        if (ui.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.setup_login_finishing),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ui.loginError?.let {
            Text(
                when (it) {
                    SetupViewModel.HTTP_BLOCKED -> stringResource(R.string.setup_login_http_blocked)
                    "access_denied" -> stringResource(R.string.setup_login_cancelled)
                    else -> stringResource(R.string.setup_login_failed)
                },
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun Addresses(viewModel: SetupViewModel, progress: StepProgress?) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    StepLayout(
        R.drawable.ic_language,
        stringResource(R.string.setup_addresses_title),
        stringResource(R.string.setup_addresses_text),
        stringResource(R.string.next),
        { viewModel.go(Step.PAIRING) },
        progress = progress,
    ) {
        InfoCard { AddressSummary(config.internalUrl, config.externalUrl, config.homeSsids) }
    }
}

@Composable
fun AddressSummary(internal: String?, external: String?, homeSsids: Set<String>) {
    val none = stringResource(R.string.not_set)
    CheckRow(
        if (internal != null) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_internal),
        internal ?: none,
    )
    CheckRow(
        if (external != null) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_external),
        external ?: stringResource(R.string.address_external_none),
    )
    CheckRow(
        if (homeSsids.isNotEmpty()) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_home_network),
        homeSsids.joinToString().ifEmpty { none },
    )
}

@Composable
private fun Pairing(
    pairing: PairingState,
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(pairing.retryAt) {
        while (now < pairing.retryAt) {
            delay(1000)
            now = System.currentTimeMillis() / 1000
        }
    }
    val stopped = pairing.error != null || pairing.noCode
    val waitSeconds = (pairing.retryAt - now).coerceAtLeast(0)
    StepLayout(
        R.drawable.ic_link,
        stringResource(R.string.setup_pairing_title),
        stringResource(R.string.setup_pairing_text),
        stringResource(R.string.setup_pairing_again).takeIf { stopped },
        viewModel::startPairing,
        progress = progress,
        onBack = back,
        primaryEnabled = waitSeconds == 0L,
    ) {
        InfoCard {
            PairingPhase.entries.dropLast(1).forEach { phase ->
                val state =
                    when {
                        pairing.phase.ordinal > phase.ordinal -> CheckState.OK
                        pairing.phase != phase -> CheckState.PENDING
                        stopped -> CheckState.FAILED
                        else -> CheckState.RUNNING
                    }
                CheckRow(state, stringResource(phaseLabel(phase)))
            }
        }
        val status =
            when {
                pairing.error != null -> errorText(pairing.error)
                pairing.noCode -> stringResource(R.string.pairing_no_code)
                pairing.phase == PairingPhase.DONE -> stringResource(R.string.pairing_done)
                pairing.slow -> stringResource(R.string.pairing_slow)
                else -> stringResource(phaseStatus(pairing.phase))
            }
        Text(
            status,
            color =
                if (stopped) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stopped && waitSeconds > 0) Text(stringResource(R.string.pairing_wait, waitSeconds))
    }
}

private fun phaseLabel(phase: PairingPhase) =
    when (phase) {
        PairingPhase.REGISTERING -> R.string.pairing_registering
        PairingPhase.FETCHING_KEY -> R.string.pairing_key
        PairingPhase.SENDING_CODE -> R.string.pairing_sending
        PairingPhase.WAITING_FOR_CODE -> R.string.pairing_waiting
        PairingPhase.CONFIRMING,
        PairingPhase.DONE -> R.string.pairing_confirming
    }

private fun phaseStatus(phase: PairingPhase) =
    when (phase) {
        PairingPhase.REGISTERING -> R.string.pairing_registering_status
        PairingPhase.FETCHING_KEY -> R.string.pairing_key_status
        PairingPhase.SENDING_CODE -> R.string.pairing_sending_status
        PairingPhase.WAITING_FOR_CODE -> R.string.pairing_waiting_status
        PairingPhase.CONFIRMING,
        PairingPhase.DONE -> R.string.pairing_confirming_status
    }

@Composable
fun errorText(error: SetupError): String =
    when (error) {
        is SetupError.Network -> stringResource(R.string.error_network)
        SetupError.NoAddress -> stringResource(R.string.error_no_address)
        SetupError.SignedOut -> stringResource(R.string.error_signed_out)
        is SetupError.Api ->
            when (error.code) {
                "no_companion_device" -> stringResource(R.string.error_no_companion)
                "rate_limited" -> stringResource(R.string.error_rate_limited)
                "invalid_code" -> stringResource(R.string.error_invalid_code)
                "not_ready" -> stringResource(R.string.error_not_ready)
                else -> stringResource(R.string.error_api, error.code)
            }
    }
