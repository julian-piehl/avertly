package de.rimuru.avertly.ui.setup

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.ConfirmSheet
import de.rimuru.avertly.ui.common.HomeNetworkEditor
import de.rimuru.avertly.ui.common.HomeNetworkSwitches
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.LocationAccess
import de.rimuru.avertly.ui.common.LocationRequest
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress
import de.rimuru.avertly.ui.common.rememberLocationRequest

@Composable
internal fun HomeNetwork(
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
    repair: Boolean,
    onDone: () -> Unit,
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    var httpWarning by rememberSaveable { mutableStateOf(false) }
    val http = config.externalUsesHttp
    // Wi-Fi names need location access; Ethernet and VPN do not
    val done =
        config.hasHomeNetwork &&
            (config.homeSsids.isEmpty() ||
                location.access == LocationAccess.ALWAYS && location.locationOn)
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
        HomeNetworkCards(viewModel, location)
    }
    if (httpWarning) {
        ConfirmSheet(
            stringResource(R.string.http_always),
            stringResource(R.string.http_always_warning),
            stringResource(R.string.http_always_confirm),
            { httpWarning = false },
        ) {
            httpWarning = false
            viewModel.continueWithoutHomeNetwork()
        }
    }
}

/** Location access, home Wi-Fi networks, Ethernet and VPN, as cards in a step. */
@Composable
internal fun HomeNetworkCards(viewModel: SetupViewModel, location: LocationRequest) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val wifi by viewModel.wifi.collectAsStateWithLifecycle()
    InfoCard { LocationRows(location) }
    InfoCard {
        Text(
            stringResource(R.string.setup_home_networks),
            style = MaterialTheme.typography.titleMedium,
        )
        HomeNetworkEditor(
            config.homeSsids,
            wifi,
            viewModel::addHomeNetwork,
            viewModel::removeHomeNetwork,
            canSuggest = location.canNameWifi,
        )
    }
    InfoCard { HomeNetworkSwitches(config, viewModel::setHomeEthernet, viewModel::setHomeVpn) }
}
