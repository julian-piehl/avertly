package de.rimuru.avertly.devtools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.PageScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class Filter(val label: Int, val kinds: Set<TraceKind>) {
    ALL(R.string.protocol_all, TraceKind.entries.toSet()),
    ALARMS(R.string.protocol_alarms, setOf(TraceKind.ALARM)),
    CHECKS(R.string.protocol_checks, setOf(TraceKind.CHECK)),
    OTHER(R.string.protocol_other, setOf(TraceKind.PUSH, TraceKind.CALL)),
}

/**
 * The [ProtocolLog], newest first. Entries stay open until tapped again, so opening another one
 * does not move the list.
 */
@Composable
fun ProtocolScreen(log: ProtocolLog, onBack: () -> Unit) {
    val traces by log.traces.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var open by rememberSaveable { mutableStateOf(longArrayOf()) }
    val shown = traces.filter { it.kind in filter.kinds }
    PageScaffold(
        stringResource(R.string.protocol_title),
        onBack,
        actions = {
            TextButton(onClick = log::clear) { Text(stringResource(R.string.protocol_clear)) }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentPadding = PaddingValues(16.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Filter.entries.forEach {
                        FilterChip(
                            selected = filter == it,
                            onClick = { filter = it },
                            label = { Text(stringResource(it.label)) },
                        )
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.protocol_empty),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            shown.forEach { trace ->
                val opened = trace.id in open
                val toggle = {
                    open =
                        if (opened) open.filter { it != trace.id }.toLongArray()
                        else open + trace.id
                }
                // Pinned while its steps scroll by, so it closes from anywhere in them, until the
                // next entry's header pushes it away; a closed one goes at once
                stickyHeader(key = "header ${trace.id}") { TraceHeader(trace, opened, toggle) }
                if (opened) item(key = "steps ${trace.id}") { TraceSteps(trace) }
            }
        }
    }
}

private val GAP = 8.dp
private val CORNER = 12.dp

/** An entry's title and summary; open, its top half, with the steps below it. */
@Composable
private fun TraceHeader(trace: Trace, open: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    Surface(
        Modifier.fillMaxWidth()
            // Opaque, as the steps scroll by under a pinned header
            .background(MaterialTheme.colorScheme.background)
            .padding(top = GAP)
            .clickable(onClick = onToggle),
        shape =
            if (open) RoundedCornerShape(topStart = CORNER, topEnd = CORNER)
            else RoundedCornerShape(CORNER),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title(trace), style = MaterialTheme.typography.titleSmall)
                Text(summary(trace), style = MaterialTheme.typography.bodySmall)
            }
            if (open) {
                TextButton(onClick = { copy(context, text(trace)) }) {
                    Text(stringResource(R.string.protocol_copy))
                }
            }
        }
    }
}

@Composable
private fun TraceSteps(trace: Trace) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(bottomStart = CORNER, bottomEnd = CORNER),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        SelectionContainer {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                trace.steps.forEach { step ->
                    Text(
                        "+${step.offsetMillis} ms  ${step.label}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    step.body?.let {
                        Text(
                            it,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

private fun title(trace: Trace) =
    listOfNotNull(
            TIME.format(Instant.ofEpochMilli(trace.startedAt)),
            trace.kind.name.lowercase(),
            trace.key,
        )
        .joinToString(" · ")

/** The first and the latest step, and how long it took between them. */
private fun summary(trace: Trace): String {
    val first = trace.steps.first()
    val last = trace.steps.last()
    return if (trace.steps.size == 1) first.label
    else "${first.label} … ${last.label} (${trace.steps.size} steps, ${last.offsetMillis} ms)"
}

/** As shown, secrets already hidden. */
private fun text(trace: Trace) =
    (listOf(title(trace)) +
            trace.steps.map { step ->
                "+${step.offsetMillis} ms  ${step.label}" + (step.body?.let { "\n$it" } ?: "")
            })
        .joinToString("\n")

/** Marked sensitive: the protocol shows addresses and IDs, so Android hides it in its preview. */
private fun copy(context: Context, text: String) {
    val clip = ClipData.newPlainText("Avertly protocol", text)
    clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

// ClipDescription.EXTRA_IS_SENSITIVE from Android 13; the plain key works on every version
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
