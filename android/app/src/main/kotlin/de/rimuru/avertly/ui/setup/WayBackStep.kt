package de.rimuru.avertly.ui.setup

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.AddressKind
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.openUrl
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.home.AddressCheckSheet
import de.rimuru.avertly.ui.home.AddressRow
import de.rimuru.avertly.ui.home.addressValidation

/**
 * Neither HA nor the app has an Internet address, so nothing gets back from the device away from
 * home. Offers to enter one here, or to set it in HA's network settings, and, without a home
 * network, offers one; none of it is forced (docs/technical/system/login.md#setup-flow).
 */
@Composable
internal fun WayBack(viewModel: SetupViewModel) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Coming back from HA's settings, e.g. with a new Internet address
    LifecycleResumeEffect(Unit) {
        viewModel.checkWayBack()
        onPauseOrDispose {}
    }
    // Stays while the user adds one, instead of vanishing at the first entry
    val offerHomeNetwork = remember { !config.hasHomeNetwork }
    val location = rememberLocationRequest(onChange = viewModel::wifiPermissionGranted)
    val missing = config.noWayBack
    val addressCheck by viewModel.addressCheck.collectAsStateWithLifecycle()
    addressCheck?.let {
        AddressCheckSheet(it, viewModel::saveCheckedAddress, viewModel::cancelAddressCheck)
    }
    StepLayout(
        R.drawable.ic_language,
        stringResource(R.string.setup_way_back_title),
        stringResource(R.string.setup_way_back_text),
        stringResource(if (missing) R.string.check_again else R.string.next),
        { if (missing) viewModel.checkWayBack() else viewModel.go(Step.PERMISSIONS) },
        secondary = if (missing) stringResource(R.string.setup_way_back_without) else null,
        onSecondary = { viewModel.go(Step.PERMISSIONS) },
    ) {
        InfoCard {
            AddressRow(
                stringResource(R.string.address_external),
                config.externalUrl,
                config.externalOrigin,
                config.external,
                haAlternative = config.external.ha ?: config.linkUrl,
                onSave = { viewModel.enterAddress(AddressKind.EXTERNAL, it) },
                onFollowHa = viewModel::followHaExternal,
                validate = addressValidation(config.internalUrl),
                haSettings =
                    viewModel
                        .networkSettingsUrl()
                        ?.takeIf { missing }
                        ?.let { { openUrl(context, it) } },
            )
        }
        if (offerHomeNetwork) {
            Text(
                stringResource(R.string.setup_way_back_home),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HomeNetworkCards(viewModel, location)
        }
    }
}
