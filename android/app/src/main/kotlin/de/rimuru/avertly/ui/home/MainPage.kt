package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.ui.alarms.ActiveAlarmsCard
import de.rimuru.avertly.ui.alarms.AlarmsViewModel
import de.rimuru.avertly.ui.alarms.RecentAlarmsCard
import de.rimuru.avertly.ui.alarms.TestAlarmControl
import de.rimuru.avertly.ui.common.Page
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
    val (issues, note) = status(viewModel, fixStep) { navigate(Screen.CONNECTION, it) }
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
        // Leaves the app, which the arrow says; without the Companion app the status card says so
        companion?.let { installed ->
            OutlinedButton(
                onClick = {
                    context.startActivity(CompanionApp.openIntent(installed, config.serverName))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.open_home_assistant_long))
                Spacer(Modifier.size(8.dp))
                Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(18.dp))
            }
        }
        ActiveAlarmsCard(alarms)
        RecentAlarmsCard(alarms, openHistory)
    }
}
