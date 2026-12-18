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
import de.rimuru.avertly.data.installation.Releases
import de.rimuru.avertly.data.report.Crash
import de.rimuru.avertly.data.server.CompanionApp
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
    val (issues, note) = status(viewModel, fixStep, navigate)
    val companion = rememberCompanionPackage()
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)
    LaunchedEffect(Unit) { alarms.refreshHistory() }

    Page(
        stringResource(R.string.app_name),
        null,
        actions = {
            IconButton(onClick = { open(Screen.SETTINGS) }) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
            }
        },
    ) {
        val testState by viewModel.testState.collectAsStateWithLifecycle()
        StatusCard(
            issues,
            remote.checking && signedIn == true,
            addressText(choice),
            note,
        ) {
            TestAlarmControl(
                testState,
                { viewModel.testAlarm(testTitle, testText) },
                { viewModel.testAlarm(testTitle, testText, locked = true) },
                { viewModel.testLocally(testTitle, testText) },
                Modifier.fillMaxWidth(),
            )
        }
        val crash by viewModel.crash.collectAsStateWithLifecycle()
        crash?.let {
            CrashCard(it, report = { open(Screen.REPORT) }, close = viewModel::closeCrash)
        }
        val update by viewModel.update.collectAsStateWithLifecycle()
        update?.let { version ->
            UpdateCard(
                version,
                open = { openUrl(context, Releases.page(version)) },
                close = viewModel::closeUpdate,
            )
        }
        // Leaves the app, which the arrow says; without the Companion app the status card says so
        companion?.let { installed ->
            OutlinedButton(
                onClick = {
                    context.startActivity(CompanionApp.openIntent(installed, config.serverName))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                OpensElsewhere(stringResource(R.string.open_home_assistant_long))
            }
        }
        ActiveAlarmsCard(alarms)
        RecentAlarmsCard(alarms, openHistory)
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
