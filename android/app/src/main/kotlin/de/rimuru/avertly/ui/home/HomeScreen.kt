package de.rimuru.avertly.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.ui.alarms.HistoryScreen
import de.rimuru.avertly.ui.setup.SetupScreen
import de.rimuru.avertly.ui.setup.Step
import de.rimuru.avertly.ui.sounds.SoundsPage

internal enum class ConnectionFocus {
    ADDRESSES
}

internal enum class Screen {
    MAIN,
    CONNECTION,
    HOME_NETWORK,
    RELIABILITY,
    ACCOUNT,
    ABOUT,
    REPORT,
    LICENSES,
    HISTORY,
    SETTINGS,
    SOUNDS,
}

/**
 * After setup: alarms first (status, active and recent alarms, test alarm), settings behind the
 * gear icon. Back returns to wherever a page was opened from.
 */
@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    // Back in the app: what it shows may have changed meanwhile, e.g. HA went down or came back
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    var stack by rememberSaveable { mutableStateOf(listOf(Screen.MAIN)) }
    val screen = stack.last()
    // The alarm the history opens with, when opened from the home screen
    var historyFocus by rememberSaveable { mutableStateOf<String?>(null) }
    // Section the Connection page scrolls to when opened from a status card fix
    var focus by rememberSaveable { mutableStateOf<ConnectionFocus?>(null) }
    // Opened any other way, a page starts at its top
    val open = { target: Screen ->
        historyFocus = null
        focus = null
        stack = stack + target
    }
    // A setup step reused to fix a problem that needs explanation, e.g. location or pairing
    var repair by rememberSaveable { mutableStateOf<Step?>(null) }
    repair?.let {
        SetupScreen(
            onDone = {
                repair = null
                viewModel.refresh()
            },
            repair = it,
        )
        return
    }
    val config by viewModel.config.collectAsStateWithLifecycle()
    val proposal by viewModel.shownProposal.collectAsStateWithLifecycle()
    proposal?.let {
        AddressProposalSheet(
            config.reported,
            it,
            viewModel::acceptAddresses,
            viewModel::declineAddresses,
        ) {
            viewModel.closeAddressProposal(it)
        }
    }
    val fixStep = { step: Step -> repair = step }
    val back = { stack = stack.dropLast(1) }
    BackHandler(enabled = screen != Screen.MAIN, onBack = back)
    when (screen) {
        Screen.MAIN ->
            MainPage(
                viewModel,
                fixStep,
                openHistory = {
                    open(Screen.HISTORY)
                    historyFocus = it
                },
            ) { target, section ->
                open(target)
                focus = section
            }
        Screen.SETTINGS -> SettingsPage(viewModel, back, open)
        Screen.CONNECTION ->
            ConnectionPage(viewModel, back, focus, fixStep) { open(Screen.HOME_NETWORK) }
        Screen.HOME_NETWORK -> HomeNetworkPage(viewModel, back)
        Screen.RELIABILITY -> ReliabilityPage(viewModel, back)
        Screen.ACCOUNT -> AccountPage(viewModel, back, fixStep)
        Screen.ABOUT -> AboutPage(viewModel, back, open = open)
        Screen.REPORT -> ReportScreen(viewModel, hiltViewModel(), back)
        Screen.LICENSES -> LicensesScreen(back)
        Screen.HISTORY -> HistoryScreen(hiltViewModel(), back, historyFocus)
        Screen.SOUNDS -> SoundsPage(hiltViewModel(), back)
    }
}
