package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.ConfirmDialog
import de.rimuru.avertly.ui.common.HomeNetworkEditor
import de.rimuru.avertly.ui.common.HomeNetworkSwitches
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.InlineEditRow
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.check
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.setup.Step
import de.rimuru.avertly.ui.setup.errorText
import kotlinx.coroutines.delay

@Composable
internal fun ConnectionPage(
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
    val wifi by viewModel.wifi.collectAsStateWithLifecycle()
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
                wifi,
                viewModel::addHomeNetwork,
                viewModel::removeHomeNetwork,
            )
            HomeNetworkSwitches(config, viewModel::setHomeEthernet, viewModel::setHomeVpn)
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
        ConfirmDialog(
            stringResource(R.string.http_always),
            stringResource(R.string.http_always_warning),
            stringResource(R.string.http_always_confirm),
            { httpWarning = false },
        ) {
            viewModel.setAllowHttpAlways(true)
            httpWarning = false
        }
    }
}

@Composable
internal fun addressText(choice: AddressChoice?): String? =
    when (choice) {
        is AddressChoice.Using ->
            stringResource(
                when (choice.address.reason) {
                    AddressReason.HOME -> R.string.address_reason_home
                    AddressReason.AWAY -> R.string.address_reason_away
                    AddressReason.ONLY_ADDRESS -> R.string.address_reason_only
                },
                choice.address.base,
            )
        is AddressChoice.None -> noAddressText(choice.reason)
        null -> null
    }

@Composable
internal fun noAddressText(reason: NoAddress) =
    stringResource(
        if (reason is NoAddress.HttpBlocked) R.string.error_http_blocked
        else R.string.error_no_address
    )

private const val FOCUS_DELAY_MS = 150L
private const val HIGHLIGHT_MS = 1500L
