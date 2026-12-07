package de.rimuru.avertly.ui.alarms

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.delayHint
import de.rimuru.avertly.data.protocol.EndReason
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.HistoryEntry
import de.rimuru.avertly.ui.alarm.AlarmActivity
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.PageScaffold
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.ValueRow

@DrawableRes
fun levelIcon(level: Level) =
    when (level) {
        Level.EMERGENCY -> R.drawable.ic_error
        Level.ALERT -> R.drawable.ic_notifications_active
        Level.INFO -> R.drawable.ic_info
    }

@Composable
fun levelColor(level: Level): Color =
    colorResource(
        when (level) {
            Level.EMERGENCY -> R.color.level_emergency
            Level.ALERT -> R.color.level_alert
            Level.INFO -> R.color.level_info
        }
    )

@Composable
private fun dateTime(seconds: Long): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        seconds * 1000,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

@Composable
private fun time(seconds: Long): String =
    DateUtils.formatDateTime(LocalContext.current, seconds * 1000, DateUtils.FORMAT_SHOW_TIME)

/** The running alarms on the home screen; a tap opens the alarm screen. Nothing while none run. */
@Composable
fun ActiveAlarmsCard(viewModel: AlarmsViewModel) {
    val active by viewModel.activeAlarms.collectAsStateWithLifecycle()
    if (active.isEmpty()) return
    val context = LocalContext.current
    InfoCard(color = MaterialTheme.colorScheme.errorContainer) {
        SectionTitle(stringResource(R.string.active_alarms))
        active.forEach { entry ->
            AlarmRow(
                level = entry.level,
                title = entry.content.title,
                subtitle =
                    listOfNotNull(
                            entry.details?.alarmTypeName,
                            stringResource(R.string.active_running, runningFor(entry.startedAt)),
                            stringResource(
                                if (entry.acknowledged) R.string.alarm_acknowledged_by_you
                                else R.string.active_not_acknowledged
                            ),
                        )
                        .joinToString(" · "),
            ) {
                context.startActivity(AlarmActivity.intent(context, entry.alarmId, review = true))
            }
        }
    }
}

/**
 * The last alarms on the home screen; a tap opens the history at that alarm, "show all" at the top.
 */
@Composable
fun RecentAlarmsCard(viewModel: AlarmsViewModel, open: (alarmId: String?) -> Unit) {
    val history by viewModel.historyEntries.collectAsStateWithLifecycle()
    InfoCard {
        SectionTitle(stringResource(R.string.history_recent))
        if (history.isEmpty()) Text(stringResource(R.string.history_empty))
        history.take(RECENT).forEach { entry ->
            AlarmRow(
                level = entry.content.level,
                title = entry.content.title,
                subtitle =
                    listOfNotNull(
                            entry.details?.alarmTypeName
                                ?: stringResource(R.string.history_test).takeIf { entry.local },
                            dateTime(entry.content.started),
                        )
                        .joinToString(" · "),
            ) {
                open(entry.alarmId)
            }
        }
        if (history.isNotEmpty()) {
            TextButton(onClick = { open(null) }, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.history_show_all, history.size))
            }
        }
    }
}

private const val RECENT = 3

@Composable
private fun AlarmRow(level: Level, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(levelIcon(level)), null, tint = levelColor(level))
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Ended alarms of the last 7 days, newest first; a tap shows the details. */
@Composable
fun HistoryScreen(viewModel: AlarmsViewModel, onBack: () -> Unit, focus: String? = null) {
    val history by viewModel.historyEntries.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val failed by viewModel.refreshFailed.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshHistory() }
    var expanded by rememberSaveable { mutableStateOf(focus) }

    PageScaffold(stringResource(R.string.history), onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (refreshing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (failed && !refreshing) {
                item {
                    Text(
                        stringResource(R.string.history_unreachable),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (history.isEmpty() && !refreshing) {
                item { Text(stringResource(R.string.history_empty)) }
            }
            items(history, key = { it.alarmId }) { entry ->
                HistoryItem(entry, expanded == entry.alarmId) {
                    expanded = if (expanded == entry.alarmId) null else entry.alarmId
                }
            }
        }
    }
}

@Composable
private fun HistoryItem(entry: HistoryEntry, expanded: Boolean, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick).animateContentSize(),
        colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(levelIcon(entry.content.level)),
                    null,
                    tint = levelColor(entry.content.level),
                )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(entry.content.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                                entry.details?.alarmTypeName
                                    ?: stringResource(R.string.history_test).takeIf {
                                        entry.local
                                    },
                                dateTime(entry.content.started),
                            )
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(
                            if (entry.acknowledgedAt != null) R.string.alarm_acknowledged_by_you
                            else R.string.history_not_acknowledged
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (expanded) HistoryDetails(entry)
        }
    }
}

@Composable
private fun HistoryDetails(entry: HistoryEntry) {
    entry.content.text?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
    ValueRow(stringResource(R.string.history_started), dateTime(entry.content.started))
    entry.receivedAt?.let { received ->
        val delay =
            delayHint(entry.delaySeconds)?.let { (hint, amount) -> stringResource(hint, amount) }
        ValueRow(
            stringResource(R.string.history_received),
            listOfNotNull(time(received), delay).joinToString(" · "),
        )
    }
    entry.displayedAt?.let { ValueRow(stringResource(R.string.history_displayed), time(it)) }
    entry.acknowledgedAt?.let {
        ValueRow(stringResource(R.string.alarm_acknowledged_by_you), time(it))
    }
    entry.details
        ?.acknowledgedBy
        ?.takeIf { it.isNotEmpty() }
        ?.let { ValueRow(stringResource(R.string.history_acknowledged_by), it.joinToString()) }
    val how =
        when {
            entry.endedByMe -> stringResource(R.string.history_ended_by_you)
            entry.endReason == EndReason.APP && entry.endedBy != null ->
                stringResource(R.string.alarm_ended_by, entry.endedBy)
            entry.endReason == EndReason.AUTO_END -> stringResource(R.string.alarm_ended_auto)
            entry.endReason == EndReason.ACTION || entry.endReason == EndReason.SIREN ->
                stringResource(R.string.alarm_ended_in_ha)
            else -> null
        }
    ValueRow(
        stringResource(R.string.history_ended),
        listOfNotNull(dateTime(entry.endedAt), how).joinToString(" · "),
    )
}
