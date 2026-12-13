package de.rimuru.avertly.ui.alarm

import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.acknowledgedByOthers
import de.rimuru.avertly.alarm.acknowledgedByYou
import de.rimuru.avertly.alarm.delayHint
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarms.runningFor
import de.rimuru.avertly.ui.common.AlarmColors
import de.rimuru.avertly.ui.common.ConfirmSheet
import de.rimuru.avertly.ui.common.alarmColors
import de.rimuru.avertly.ui.common.alarmIcon
import de.rimuru.avertly.ui.common.alarmPalette
import de.rimuru.avertly.ui.theme.AvertlyTheme
import io.github.timoptr.mdiicons.rememberImageVector
import java.util.Date

/**
 * All active alarms as pages, the most important first. Acknowledge applies to the shown alarm,
 * "acknowledge all" appears with more than one, ending for everyone asks first.
 */
@Composable
fun AlarmScreen(
    pages: List<AlarmEntry>,
    request: AlarmRequest?,
    onDisplayed: (String) -> Unit,
    onAcknowledge: (String) -> Unit,
    onAcknowledgeAll: () -> Unit,
    onEnd: (String) -> Unit,
    onClose: () -> Unit,
) {
    if (pages.isEmpty()) return
    val initial = pages.indexOfFirst { it.alarmId == request?.alarmId }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { pages.size }
    val snackbar = remember { SnackbarHostState() }
    val newAlarm = stringResource(R.string.alarm_new)
    var confirmEnd by rememberSaveable { mutableStateOf<String?>(null) }

    // A new alarm of the same or a higher level comes to the front
    var front by remember { mutableStateOf(pages.first().alarmId) }
    LaunchedEffect(pages.first().alarmId) {
        val first = pages.first()
        if (first.alarmId != front && !first.acknowledged) {
            front = first.alarmId
            pager.animateScrollToPage(0)
            snackbar.showSnackbar(newAlarm)
        }
    }
    // A notification tap while the screen is open: its alarm, and the question to end it
    LaunchedEffect(request) {
        val index = pages.indexOfFirst { it.alarmId == request?.alarmId }
        if (index >= 0) {
            pager.scrollToPage(index)
            if (request?.confirmEnd == true && pages[index].canEnd)
                confirmEnd = pages[index].alarmId
        }
    }
    val current = pages.getOrNull(pager.currentPage) ?: pages.first()
    LaunchedEffect(current.alarmId) { onDisplayed(current.alarmId) }
    val unacknowledged = pages.count { !it.acknowledged }
    val colors = screenColors(current.content)

    Scaffold(
        containerColor = colors.container,
        contentColor = colors.onContainer,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
            if (pages.size > 1) {
                Text(
                    stringResource(R.string.alarm_position, pager.currentPage + 1, pages.size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            HorizontalPager(pager, modifier = Modifier.weight(1f)) { index ->
                AlarmPage(pages[index], screenColors(pages[index].content).accent)
            }
            // Sliders, not buttons: safe against touches while taking the phone out of a pocket
            if (!current.acknowledged) {
                SlideToConfirm(
                    stringResource(R.string.alarm_acknowledge),
                    { onAcknowledge(current.alarmId) },
                    trackColor = colors.accent,
                    contentColor = colors.onAccent,
                )
            } else {
                Button(
                    onClick = onClose,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent,
                        ),
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                ) {
                    Text(stringResource(R.string.alarm_close))
                }
            }
            if (unacknowledged > 1) {
                Spacer(Modifier.height(12.dp))
                // Secondary: only a tint of the alarm's color, the thumb in full
                SlideToConfirm(
                    stringResource(R.string.alarm_acknowledge_all),
                    onAcknowledgeAll,
                    height = 56.dp,
                    trackColor = colors.accent.copy(alpha = 0.16f),
                    contentColor = colors.accent,
                    thumbColor = colors.accent,
                    arrowColor = colors.onAccent,
                )
            }
            if (current.canEnd) {
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = { confirmEnd = current.alarmId },
                    colors =
                        ButtonDefaults.textButtonColors(
                            // The error color can vanish on an alarm's own color, e.g. on black
                            contentColor =
                                if (alarmPalette(current.content.color) != null) colors.onContainer
                                else MaterialTheme.colorScheme.error
                        ),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(stringResource(R.string.alarm_end))
                }
            }
        }
    }

    confirmEnd
        ?.let { id -> pages.find { it.alarmId == id } }
        ?.let { entry ->
            ConfirmSheet(
                stringResource(R.string.alarm_end_confirm, entry.content.title),
                stringResource(R.string.alarm_end_confirm_text),
                stringResource(R.string.alarm_end),
                { confirmEnd = null },
                destructive = true,
            ) {
                confirmEnd = null
                onEnd(entry.alarmId)
            }
        }
}

/** The alarm's own colors, else its level's from the theme. */
@Composable
private fun screenColors(alarm: AlarmContent): AlarmColors =
    alarmColors(alarm.color)
        ?: when (alarm.level) {
            Level.EMERGENCY ->
                with(MaterialTheme.colorScheme) {
                    AlarmColors(errorContainer, onErrorContainer, error, onError, error)
                }
            Level.ALERT ->
                with(MaterialTheme.colorScheme) {
                    AlarmColors(
                        secondaryContainer,
                        onSecondaryContainer,
                        secondary,
                        onSecondary,
                        secondary,
                    )
                }
            Level.INFO ->
                with(MaterialTheme.colorScheme) {
                    AlarmColors(surface, onSurface, primary, onPrimary, primary)
                }
        }

@Composable
private fun AlarmPage(entry: AlarmEntry, iconTint: Color) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        alarmIcon(entry.content.icon)?.let {
            Icon(it.rememberImageVector(), null, Modifier.size(72.dp), tint = iconTint)
            Spacer(Modifier.height(16.dp))
        }
        Text(
            entry.content.title,
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
        )
        entry.content.text?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(
                R.string.alarm_started,
                DateFormat.getTimeFormat(context).format(Date(entry.startedAt * 1000)),
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(R.string.alarm_running, runningFor(entry.startedAt)),
            style = MaterialTheme.typography.bodyLarge,
        )
        delayHint(entry.delaySeconds)?.let { (hint, amount) ->
            Text(stringResource(hint, amount), color = MaterialTheme.colorScheme.error)
        }
        val resources = LocalResources.current
        listOfNotNull(resources.acknowledgedByYou(entry), resources.acknowledgedByOthers(entry))
            .forEach {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AlarmScreenPreview() {
    val fire =
        AlarmContent("fire", "type", Level.EMERGENCY, "Fire alarm", "Smoke in the kitchen", 0)
    val details =
        Alarm(
            "fire",
            "type",
            Level.EMERGENCY,
            "Fire alarm",
            started = 0,
            ended = null,
            canEnd = true,
            acknowledged = false,
            alarmTypeName = "Fire",
            acknowledgedBy = listOf("Anna"),
            acknowledgedOn = emptyList(),
            acknowledgedElsewhere = false,
        )
    AvertlyTheme {
        AlarmScreen(
            pages =
                listOf(
                    AlarmEntry(fire, receivedAt = 300, delaySeconds = 300, details = details),
                    AlarmEntry(fire.copy(alarmId = "door", level = Level.ALERT), receivedAt = 0),
                ),
            request = null,
            onDisplayed = {},
            onAcknowledge = {},
            onAcknowledgeAll = {},
            onEnd = {},
            onClose = {},
        )
    }
}
