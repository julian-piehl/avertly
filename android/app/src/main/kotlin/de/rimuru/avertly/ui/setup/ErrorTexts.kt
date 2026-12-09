package de.rimuru.avertly.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import de.rimuru.avertly.data.installation.SetupError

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
