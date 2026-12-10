package de.rimuru.avertly.ui.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.rememberCompanionPackage

/** Alarms come through the Companion app: without it nothing can work, so it comes first. */
@Composable
internal fun Companion(viewModel: SetupViewModel, back: (() -> Unit)?) {
    val context = LocalContext.current
    val installed = rememberCompanionPackage() != null
    StepLayout(
        R.drawable.ic_home,
        stringResource(R.string.setup_companion_title),
        stringResource(R.string.setup_companion_text),
        stringResource(R.string.next),
        { viewModel.go(Step.SERVER) },
        primaryEnabled = installed,
        onBack = back,
    ) {
        if (installed) {
            CheckRow(CheckState.OK, stringResource(R.string.setup_companion_installed))
        } else {
            FilledTonalButton(
                onClick = { context.startActivity(CompanionApp.storeIntent(context)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OpensElsewhere(stringResource(R.string.companion_install))
            }
        }
    }
}

@Composable
internal fun Welcome(viewModel: SetupViewModel) {
    val context = LocalContext.current
    StepLayout(
        R.drawable.ic_alarm,
        stringResource(R.string.setup_welcome_title),
        stringResource(R.string.setup_welcome_text),
        stringResource(R.string.setup_welcome_start),
        { viewModel.go(if (companionInstalled(context)) Step.SERVER else Step.COMPANION) },
    ) {
        InfoCard {
            listOf(
                    R.string.welcome_point_lock,
                    R.string.welcome_point_silent,
                    R.string.welcome_point_private,
                )
                .forEach {
                    CheckRow(CheckState.OK, stringResource(it))
                }
        }
    }
}
