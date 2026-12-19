package de.rimuru.avertly.ui.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.TestState
import de.rimuru.avertly.data.installation.Releases
import de.rimuru.avertly.data.report.Crash
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.HistoryEntry
import de.rimuru.avertly.ui.alarms.ActiveAlarmsCard
import de.rimuru.avertly.ui.alarms.AlarmsViewModel
import de.rimuru.avertly.ui.alarms.RecentAlarmsCard
import de.rimuru.avertly.ui.alarms.TestAlarmControl
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.openUrl
import de.rimuru.avertly.ui.common.rememberCompanionPackage
import de.rimuru.avertly.ui.setup.Step

@Composable
internal fun MainPage(
    viewModel: HomeViewModel,
    fixStep: (Step) -> Unit,
    openHistory: (String?) -> Unit,
    navigate: (Screen, ConnectionFocus?) -> Unit,
) {
    val open = { screen: Screen -> navigate(screen, null) }
    val alarms: AlarmsViewModel = hiltViewModel()
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val testState by viewModel.testState.collectAsStateWithLifecycle()
    val crash by viewModel.crash.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val active by alarms.activeAlarms.collectAsStateWithLifecycle()
    val history by alarms.historyEntries.collectAsStateWithLifecycle()
    val (issues, note) = status(viewModel, fixStep, navigate)
    val companion = rememberCompanionPackage()
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)
    LaunchedEffect(Unit) { alarms.refreshHistory() }

    MainContent(
        issues = issues,
        note = note,
        checking = remote.checking && signedIn == true,
        address = addressText(choice),
        testState = testState,
        onTest = { viewModel.testAlarm(testTitle, testText) },
        onTestLocked = { viewModel.testAlarm(testTitle, testText, locked = true) },
        onTestLocally = { viewModel.testLocally(testTitle, testText) },
        crash = crash,
        onReport = { open(Screen.REPORT) },
        onCloseCrash = viewModel::closeCrash,
        update = update,
        onOpenUpdate = { version -> openUrl(context, Releases.page(version)) },
        onCloseUpdate = viewModel::closeUpdate,
        // Without the Companion app the status card says so
        onOpenHomeAssistant =
            companion?.let { installed ->
                { context.startActivity(CompanionApp.openIntent(installed, config.serverName)) }
            },
        active = active,
        history = history,
        openHistory = openHistory,
        openSettings = { open(Screen.SETTINGS) },
    )
}

/** The home screen from its state: status, cards, the active and the last alarms. */
@Composable
internal fun MainContent(
    issues: List<Issue>,
    note: Issue?,
    checking: Boolean,
    address: String?,
    testState: TestState,
    onTest: () -> Unit,
    onTestLocked: () -> Unit,
    onTestLocally: () -> Unit,
    crash: Crash?,
    onReport: () -> Unit,
    onCloseCrash: () -> Unit,
    update: String?,
    onOpenUpdate: (String) -> Unit,
    onCloseUpdate: () -> Unit,
    /** Null without the Companion app, which opens Home Assistant. */
    onOpenHomeAssistant: (() -> Unit)?,
    active: List<AlarmEntry>,
    history: List<HistoryEntry>,
    openHistory: (String?) -> Unit,
    openSettings: () -> Unit,
    /** The development build's name unless given, as in the launcher. */
    title: String = stringResource(R.string.app_name),
) {
    Page(
        title,
        null,
        actions = {
            IconButton(onClick = openSettings) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
            }
        },
    ) {
        StatusCard(issues, checking, address, note) {
            TestAlarmControl(
                testState,
                onTest,
                onTestLocked,
                onTestLocally,
                Modifier.fillMaxWidth(),
            )
        }
        crash?.let { CrashCard(it, report = onReport, close = onCloseCrash) }
        update?.let { version ->
            UpdateCard(version, open = { onOpenUpdate(version) }, close = onCloseUpdate)
        }
        // Leaves the app, which the arrow says
        onOpenHomeAssistant?.let { openHa ->
            OutlinedButton(onClick = openHa, modifier = Modifier.fillMaxWidth()) {
                OpensElsewhere(stringResource(R.string.open_home_assistant_long))
            }
        }
        ActiveAlarmsCard(active)
        RecentAlarmsCard(history, openHistory)
    }
}

/** The app crashed since the last look: report it, or not now. */
@Composable
private fun CrashCard(crash: Crash, report: () -> Unit, close: () -> Unit) {
    val time =
        DateUtils.formatDateTime(
            LocalContext.current,
            crash.time,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
        )
    InfoCard {
        Text(stringResource(R.string.crash_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.crash_text, time), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = report) { Text(stringResource(R.string.crash_report)) }
            TextButton(onClick = close) { Text(stringResource(R.string.crash_close)) }
        }
    }
}

/** A newer version in HA: its release page, or closed until the next version. */
@Composable
private fun UpdateCard(version: String, open: () -> Unit, close: () -> Unit) {
    InfoCard {
        Text(
            stringResource(R.string.update_available, version),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(R.string.update_detail), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = open) { OpensElsewhere(stringResource(R.string.update_release_page)) }
            TextButton(onClick = close) { Text(stringResource(R.string.update_close)) }
        }
    }
}
