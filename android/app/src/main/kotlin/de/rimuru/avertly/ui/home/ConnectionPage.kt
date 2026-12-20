package de.rimuru.avertly.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressOrigin
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSetting
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.data.server.IntegrationLinks
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.ui.common.AddressCheck
import de.rimuru.avertly.ui.common.AddressKind
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.ChoiceRow
import de.rimuru.avertly.ui.common.ConfirmSheet
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.InlineEditRow
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.check
import de.rimuru.avertly.ui.common.openUrl
import de.rimuru.avertly.ui.setup.Step
import de.rimuru.avertly.ui.setup.errorText
import de.rimuru.avertly.ui.setup.homeNetworkNames
import de.rimuru.avertly.ui.setup.originLabel
import kotlinx.coroutines.delay

@Composable
internal fun ConnectionPage(
    viewModel: HomeViewModel,
    onBack: () -> Unit,
    focus: ConnectionFocus?,
    fixStep: (Step) -> Unit,
    openHomeNetwork: () -> Unit,
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val addressCheck by viewModel.addressCheck.collectAsStateWithLifecycle()
    addressCheck?.let {
        AddressCheckSheet(it, viewModel::saveCheckedAddress, viewModel::cancelAddressCheck)
    }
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
    val context = LocalContext.current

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
            AddressRow(
                stringResource(R.string.address_external),
                config.externalUrl,
                config.externalOrigin,
                config.external,
                haAlternative = config.external.ha ?: config.linkUrl,
                onSave = { viewModel.enterAddress(AddressKind.EXTERNAL, it) },
                onFollowHa = viewModel::followHaExternal,
                validate = addressValidation(config.internalUrl),
                proposed =
                    config.proposed
                        ?.takeIf { it.external != config.external.ha }
                        ?.let {
                            Proposed(it.external)
                        },
                onReview = viewModel::openAddressProposal,
                haSettings =
                    networkSettings(choice, config.internalUrl)
                        ?.takeIf { config.externalUrl == null }
                        ?.let { { openUrl(context, it) } },
            )
            AddressRow(
                stringResource(R.string.address_internal),
                config.internalUrl,
                config.internalOrigin,
                config.internal,
                haAlternative = config.internal.ha,
                onSave = { viewModel.enterAddress(AddressKind.INTERNAL, it) },
                onFollowHa = viewModel::followHaInternal,
                validate = addressValidation(config.externalUrl),
                proposed =
                    config.proposed
                        ?.takeIf { it.internal != config.internal.ha }
                        ?.let {
                            Proposed(it.internal)
                        },
                onReview = viewModel::openAddressProposal,
            )
            Text(
                stringResource(R.string.addresses_explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Only matters for an http Internet address; still shown while allowed, so it can be undone
        if (config.externalUsesHttp || config.allowHttpAlways) {
            InfoCard { HttpSetting(config.allowHttpAlways, viewModel::setAllowHttpAlways) }
        }

        InfoCard {
            NavigationRow(
                R.drawable.ic_wifi,
                stringResource(R.string.address_home_network),
                homeNetworkNames(config).joinToString().ifEmpty {
                    stringResource(R.string.not_set)
                },
                openHomeNetwork,
            )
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
}

@Composable
internal fun addressText(choice: AddressChoice?): String? =
    when (choice) {
        is AddressChoice.Using -> {
            val using =
                stringResource(
                    when (choice.address.reason) {
                        AddressReason.HOME -> R.string.address_reason_home
                        AddressReason.AWAY -> R.string.address_reason_away
                        AddressReason.ONLY_ADDRESS -> R.string.address_reason_only
                        AddressReason.LINK -> R.string.address_reason_link
                    },
                    choice.address.base,
                )
            if (choice.failed.isEmpty()) using
            else stringResource(R.string.address_failed, using, choice.failed.joinToString())
        }
        is AddressChoice.None -> noAddressText(choice.reason)
        null -> null
    }

@Composable
internal fun noAddressText(reason: NoAddress) =
    stringResource(
        when (reason) {
            NoAddress.HttpBlocked -> R.string.error_http_blocked
            NoAddress.AwayFromHome -> R.string.error_away_from_home
            NoAddress.NotConfigured -> R.string.error_no_address
        }
    )

private const val FOCUS_DELAY_MS = 150L
private const val HIGHLIGHT_MS = 1500L

/** What HA reports for an address while that waits for the user's OK; null when it has none. */
internal data class Proposed(val url: String?)

/**
 * One address with where it comes from, editable, and a way back to HA's value. A [proposed] one
 * replaces where it comes from, since that is about to change, and [onReview] opens it.
 */
@Composable
internal fun AddressRow(
    label: String,
    url: String?,
    origin: AddressOrigin?,
    setting: AddressSetting,
    haAlternative: String?,
    onSave: (String) -> Unit,
    onFollowHa: () -> Unit,
    validate: (String) -> String?,
    proposed: Proposed? = null,
    onReview: () -> Unit = {},
    haSettings: (() -> Unit)? = null,
) {
    // Only a changed address with one from HA to go back to shows HA's, so few addresses appear
    val canFollowHa = setting.manual && haAlternative != null
    Column {
        InlineEditRow(
            label,
            url,
            stringResource(R.string.not_set),
            onSave,
            KeyboardType.Uri,
            validate,
            action =
                if (canFollowHa) {
                    {
                        IconButton(onClick = onFollowHa) {
                            Icon(
                                painterResource(R.drawable.ic_restore),
                                stringResource(R.string.addresses_use_ha),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                } else null,
        )
        if (proposed != null) {
            Text(
                proposed.url?.let { stringResource(R.string.address_proposal_pending, it) }
                    ?: stringResource(R.string.address_proposal_pending_none),
                Modifier.clickable(onClickLabel = stringResource(R.string.address_proposal_check)) {
                    onReview()
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            return@Column
        }
        val originText =
            when {
                !canFollowHa -> originLabel(origin, setting, haAlternative)
                url == null -> stringResource(R.string.address_unused_ha_has, haAlternative!!)
                else -> stringResource(R.string.address_entered_ha_has, haAlternative!!)
            }
        originText?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        haSettings?.let {
            TextButton(onClick = it) { OpensElsewhere(stringResource(R.string.address_set_in_ha)) }
        }
    }
}

/**
 * Where an http address may be used, with what each choice means. "Everywhere" takes effect only
 * after the warning is confirmed; until then the selection stays where it was
 * (docs/technical/security.md#transport).
 */
@Composable
internal fun HttpSetting(everywhere: Boolean, onChange: (Boolean) -> Unit) {
    var warning by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_lock),
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.http_always),
                Modifier.padding(start = 16.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        ChoiceRow(
            stringResource(R.string.http_home_only),
            stringResource(R.string.http_home_only_detail),
            selected = !everywhere,
        ) {
            onChange(false)
        }
        ChoiceRow(
            stringResource(R.string.http_everywhere),
            stringResource(R.string.http_everywhere_detail),
            selected = everywhere,
        ) {
            if (!everywhere) warning = true
        }
    }
    if (warning) {
        ConfirmSheet(
            stringResource(R.string.http_everywhere),
            stringResource(R.string.http_always_warning),
            stringResource(R.string.http_always_confirm),
            { warning = false },
            destructive = true,
        ) {
            warning = false
            onChange(true)
        }
    }
}

/** The address being checked before it is saved, and why it was not if HA did not answer. */
@Composable
internal fun AddressCheckSheet(
    check: AddressCheck,
    onSaveAnyway: () -> Unit,
    onCancel: () -> Unit,
) {
    val text =
        when (check.result) {
            null -> stringResource(R.string.setup_server_testing)
            ConnectionResult.CERTIFICATE -> stringResource(R.string.setup_server_certificate)
            ConnectionResult.NO_INTEGRATION -> stringResource(R.string.setup_server_no_integration)
            else ->
                stringResource(
                    if (check.kind == AddressKind.INTERNAL) R.string.address_check_local
                    else R.string.setup_server_unreachable
                )
        }
    ConfirmSheet(
        check.url,
        text,
        stringResource(R.string.address_save_anyway),
        onCancel,
        busy = check.result == null,
        cancelWhileBusy = true,
        onConfirm = onSaveAnyway,
    )
}

/** Refuses what is no address, and an empty one when [other] is not set either. */
@Composable
internal fun addressValidation(other: String?): (String) -> String? {
    val invalid = stringResource(R.string.setup_server_invalid)
    val needOne = stringResource(R.string.address_need_one)
    return { text ->
        when {
            text.isEmpty() && other == null -> needOne
            text.isNotEmpty() && AddressPolicy.normalize(text) == null -> invalid
            else -> null
        }
    }
}

/** HA's network settings, at the address in use or else the local one; null without either. */
internal fun networkSettings(choice: AddressChoice?, internalUrl: String?): String? =
    ((choice as? AddressChoice.Using)?.address?.base ?: internalUrl)?.let(
        IntegrationLinks::networkSettings
    )
