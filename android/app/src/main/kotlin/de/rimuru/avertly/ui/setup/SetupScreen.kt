package de.rimuru.avertly.ui.setup

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.ui.alarms.TestAlarmControl
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.PermissionChecklist
import de.rimuru.avertly.ui.common.StepLayout
import de.rimuru.avertly.ui.common.StepProgress

private val COUNTED = Step.SERVER.ordinal..Step.TEST.ordinal

private fun Step.progress() =
    StepProgress(ordinal - Step.SERVER.ordinal + 1, COUNTED.last - COUNTED.first + 1)

@Composable
/**
 * The setup, or with [repair] a single step of it opened from the main page to fix a problem: no
 * progress, and back or success return to the main page via [onDone].
 */
fun SetupScreen(
    onDone: () -> Unit,
    repair: Step? = null,
    viewModel: SetupViewModel = hiltViewModel(key = repair?.let { "repair_$it" } ?: "setup"),
) {
    // Once per opening, not again when the activity is recreated and the view model stays; after
    // the process was killed the view model is new and starts again
    var started by rememberSaveable(repair) { mutableStateOf(false) }
    LaunchedEffect(repair) {
        if (!started || viewModel.ui.value.step == null) viewModel.start(repair)
        started = true
    }
    LaunchedEffect(viewModel) { viewModel.receiveLogins() }
    // Setup's network stops counting as home once the screen is left
    val leave = {
        viewModel.leave()
        onDone()
    }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(ui.finished) { if (ui.finished) leave() }
    val step = ui.step ?: return
    val context = LocalContext.current
    // Back only within the steps before the login; afterwards the state lives in HA
    val back: (() -> Unit)? =
        when {
            repair != null -> leave
            step == Step.COMPANION -> {
                { viewModel.go(Step.WELCOME) }
            }
            step.ordinal in Step.SERVER.ordinal..Step.LOGIN.ordinal -> {
                {
                    val previous = Step.entries[step.ordinal - 1]
                    viewModel.go(
                        if (previous == Step.COMPANION && companionInstalled(context)) Step.WELCOME
                        else previous
                    )
                }
            }
            else -> null
        }
    BackHandler(enabled = back != null) { back?.invoke() }
    val progress = step.progress().takeIf { repair == null }
    when (step) {
        Step.WELCOME -> Welcome(viewModel)
        Step.COMPANION -> Companion(viewModel, back)
        Step.SERVER -> Server(ui, viewModel, progress, back)
        Step.HOME_NETWORK -> HomeNetwork(viewModel, progress, back, repair != null, leave)
        Step.LOGIN -> Login(ui, viewModel, progress, back)
        Step.ADDRESSES -> Addresses(viewModel, progress)
        Step.WAY_BACK -> WayBack(viewModel)
        Step.PAIRING -> Pairing(ui.pairing, viewModel, progress, back)
        Step.PERMISSIONS -> {
            val config by viewModel.config.collectAsStateWithLifecycle()
            StepLayout(
                R.drawable.ic_shield_with_heart,
                stringResource(R.string.setup_permissions_title),
                stringResource(R.string.setup_permissions_text),
                stringResource(R.string.next),
                { viewModel.go(Step.TEST) },
                progress = progress,
            ) {
                InfoCard { PermissionChecklist(AddressPolicy.needsLocalNetwork(config)) }
            }
        }
        Step.TEST -> {
            val title = stringResource(R.string.test_alarm_title)
            val text = stringResource(R.string.test_alarm_text)
            StepLayout(
                R.drawable.ic_celebration,
                stringResource(R.string.setup_test_title),
                stringResource(R.string.setup_test_text),
                stringResource(R.string.finish),
                {
                    viewModel.finish()
                    leave()
                },
                progress = progress,
            ) {
                val testState by viewModel.testState.collectAsStateWithLifecycle()
                TestAlarmControl(
                    testState,
                    { viewModel.testAlarm(title, text) },
                    { viewModel.testAlarm(title, text, locked = true) },
                    { viewModel.testLocally(title, text) },
                    Modifier.fillMaxWidth(),
                    Alignment.CenterHorizontally,
                )
            }
        }
    }
}

internal fun companionInstalled(context: Context) = CompanionApp.installedPackage(context) != null
