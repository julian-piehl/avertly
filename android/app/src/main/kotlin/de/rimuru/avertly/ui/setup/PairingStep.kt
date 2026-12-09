package de.rimuru.avertly.ui.setup

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress
import kotlinx.coroutines.delay

@Composable
internal fun Pairing(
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
