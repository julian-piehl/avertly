package de.rimuru.avertly.ui.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress

@Composable
internal fun Server(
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
