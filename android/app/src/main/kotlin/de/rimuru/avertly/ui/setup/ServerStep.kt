package de.rimuru.avertly.ui.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.rimuru.avertly.R
import de.rimuru.avertly.data.health.LocalNetworkAccess
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.data.server.IntegrationLinks
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress
import de.rimuru.avertly.ui.common.openUrl
import de.rimuru.avertly.ui.common.rememberLocalNetworkRequest

@Composable
internal fun Server(
    ui: SetupUi,
    viewModel: SetupViewModel,
    progress: StepProgress?,
    back: (() -> Unit)?,
) {
    val input = ui.serverInput
    val base = AddressPolicy.normalize(input)
    val valid = base != null
    val missing = ui.connection == ConnectionResult.NO_INTEGRATION && base != null
    val localNetwork = rememberLocalNetworkAsk(base, viewModel::submitServer)
    val blocked = ui.connection == ConnectionResult.UNREACHABLE && localNetwork.missing
    StepLayout(
        R.drawable.ic_dns,
        stringResource(R.string.setup_server_title),
        stringResource(R.string.setup_server_text),
        stringResource(if (missing) R.string.setup_check_again else R.string.setup_server_connect),
        localNetwork.connect,
        progress = progress,
        onBack = back,
        primaryEnabled = valid && !ui.busy,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = viewModel::editServer,
            label = { Text(stringResource(R.string.setup_server_label)) },
            singleLine = true,
            isError = !valid || (ui.connection != null && ui.connection != ConnectionResult.OK),
            supportingText = {
                val error =
                    when {
                        !valid -> R.string.setup_server_invalid
                        blocked -> R.string.setup_server_local_blocked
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
                KeyboardActions(onGo = { if (valid && !ui.busy) localNetwork.connect() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (blocked && !ui.busy) {
            OutlinedButton(onClick = localNetwork.allow, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.allow))
            }
        } else if (localNetwork.asksFirst && ui.connection == null && !ui.busy) {
            Text(
                stringResource(R.string.setup_server_local_network),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (missing && !ui.busy) IntegrationGuide(base!!)
        if (ui.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.setup_server_testing),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Android 17 blocks the local network without a permission: asked before testing a local address,
 * after the step said why, and offered again when the test fails without it.
 */
private class LocalNetworkAsk(
    /** The address is local and the permission missing. */
    val missing: Boolean,
    /** Connecting asks Android first. */
    val asksFirst: Boolean,
    val connect: () -> Unit,
    val allow: () -> Unit,
)

@Composable
private fun rememberLocalNetworkAsk(base: String?, submit: () -> Unit): LocalNetworkAsk {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(LocalNetworkAccess.granted(context)) }
    LifecycleResumeEffect(Unit) {
        granted = LocalNetworkAccess.granted(context)
        onPauseOrDispose {}
    }
    // Tests the address once Android's dialog is answered, whatever the answer
    var submitAfter by remember { mutableStateOf(false) }
    val request = rememberLocalNetworkRequest {
        granted = LocalNetworkAccess.granted(context)
        if (submitAfter) {
            submitAfter = false
            submit()
        }
    }
    val missing =
        base != null && AddressPolicy.needsLocalNetwork(AddressPolicy.entered(base)) && !granted
    val asksFirst = missing && !request.blocked
    return LocalNetworkAsk(
        missing,
        asksFirst,
        connect = {
            if (asksFirst) {
                submitAfter = true
                request.request()
            } else submit()
        },
        allow = {
            submitAfter = !request.blocked
            request.request()
        },
    )
}

/** HA answers, but without Avertly: how to install it, opening the user's own HA. */
@Composable
private fun IntegrationGuide(base: String) {
    val context = LocalContext.current
    InfoCard {
        Text(
            stringResource(R.string.setup_integration_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(R.string.setup_integration_text))
        // Installing opens the setup by itself (docs/technical/system/login.md#login)
        FilledTonalButton(
            onClick = { openUrl(context, IntegrationLinks.marketplace(base)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OpensElsewhere(stringResource(R.string.setup_integration_install))
        }
        Text(
            stringResource(R.string.setup_integration_add_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { openUrl(context, IntegrationLinks.addIntegration(base)) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OpensElsewhere(stringResource(R.string.setup_integration_add))
        }
        TextButton(onClick = { openUrl(context, IntegrationLinks.guide()) }) {
            OpensElsewhere(stringResource(R.string.setup_integration_guide))
        }
    }
}
