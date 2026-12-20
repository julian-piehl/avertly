package de.rimuru.avertly.ui.setup

import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressOrigin
import de.rimuru.avertly.data.server.AddressSetting
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress

@Composable
internal fun Login(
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
                    SetupViewModel.AWAY_FROM_HOME ->
                        stringResource(R.string.setup_login_away_from_home)
                    "access_denied" -> stringResource(R.string.setup_login_cancelled)
                    else -> stringResource(R.string.setup_login_failed)
                },
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
internal fun Addresses(viewModel: SetupViewModel, progress: StepProgress?) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    StepLayout(
        R.drawable.ic_language,
        stringResource(R.string.setup_addresses_title),
        stringResource(R.string.setup_addresses_text),
        stringResource(R.string.next),
        { viewModel.go(Step.PAIRING) },
        progress = progress,
    ) {
        InfoCard { AddressSummary(config) }
    }
}

@Composable
fun AddressSummary(config: ServerConfig) {
    val internal = config.internalUrl
    val external = config.externalUrl
    val none = stringResource(R.string.not_set)
    val home = homeNetworkNames(config)
    // Where each address comes from, so it is clear what follows HA
    fun detail(url: String?, origin: String?) =
        url?.let { listOfNotNull(it, origin).joinToString("\n") }.orEmpty()
    CheckRow(
        if (internal != null) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_internal),
        detail(internal, originLabel(config.internalOrigin, config.internal, config.internal.ha))
            .ifEmpty { none },
    )
    CheckRow(
        if (external != null) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_external),
        detail(
                external,
                originLabel(
                    config.externalOrigin,
                    config.external,
                    config.external.ha ?: config.linkUrl,
                ),
            )
            .ifEmpty { stringResource(R.string.address_external_none) },
    )
    CheckRow(
        if (home.isNotEmpty()) CheckState.OK else CheckState.PENDING,
        stringResource(R.string.address_home_network),
        home.joinToString().ifEmpty { none },
    )
}

/** The home network as the user set it: Wi-Fi entries, then Ethernet and VPN if switched on. */
@Composable
fun homeNetworkNames(config: ServerConfig): List<String> =
    config.homeSsids.toList() +
        listOfNotNull(
            stringResource(R.string.home_ethernet).takeIf { config.homeEthernet },
            stringResource(R.string.home_vpn).takeIf { config.homeVpn },
        )

/**
 * Where an address comes from: HA, Home Assistant Link, or the user, and then whether HA has one.
 */
@Composable
fun originLabel(origin: AddressOrigin?, setting: AddressSetting, haAlternative: String?): String? =
    stringResource(
        when {
            origin == null -> if (setting.manual) return null else R.string.address_not_in_ha
            origin == AddressOrigin.HOME_ASSISTANT -> R.string.address_from_ha
            origin == AddressOrigin.LINK -> R.string.address_from_link
            setting.manual && haAlternative != null -> R.string.address_entered
            else -> R.string.address_entered_not_in_ha
        }
    )
