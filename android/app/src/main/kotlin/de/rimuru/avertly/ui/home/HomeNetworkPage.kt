package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.HomeNetworkEditor
import de.rimuru.avertly.ui.common.HomeNetworkSwitches
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.LocationAccess
import de.rimuru.avertly.ui.common.LocationRows
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.rememberLocationRequest

/** What counts as home, laid out like the Companion app's home network screen. */
@Composable
internal fun HomeNetworkPage(viewModel: HomeViewModel, onBack: () -> Unit) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val wifi by viewModel.wifi.collectAsStateWithLifecycle()
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)

    Page(stringResource(R.string.address_home_network), onBack) {
        Text(
            stringResource(R.string.home_network_explanation),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle(stringResource(R.string.setup_home_networks))
        // Before anything is entered, and only while something is missing: Wi-Fi names are only
        // recognized with location access
        if (!(location.access == LocationAccess.ALWAYS && location.locationOn)) {
            InfoCard {
                Text(
                    stringResource(R.string.home_network_location_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(R.string.home_network_location),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LocationRows(location)
            }
        }
        InfoCard {
            HomeNetworkEditor(
                config.homeSsids,
                wifi,
                viewModel::addHomeNetwork,
                viewModel::removeHomeNetwork,
                canSuggest = location.canNameWifi,
            )
            Text(
                stringResource(R.string.home_network_bssid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        InfoCard {
            HomeNetworkSwitches(config, viewModel::setHomeEthernet, viewModel::setHomeVpn)
        }

        if (config.hasHomeNetwork) {
            InfoCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row {
                    Icon(painterResource(R.drawable.ic_info), null)
                    Text(
                        stringResource(R.string.home_network_warning),
                        Modifier.padding(start = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
