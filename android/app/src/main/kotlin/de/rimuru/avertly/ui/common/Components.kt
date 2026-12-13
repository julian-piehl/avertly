package de.rimuru.avertly.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import kotlinx.coroutines.launch

/** A grouped block of rows, like the cards in the Companion app's settings. */
@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    color: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = color ?: MaterialTheme.colorScheme.surfaceContainer
            ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

/** A navigation row: icon, title, current state underneath and a chevron. */
@Composable
fun NavigationRow(@DrawableRes icon: Int, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A label with its value, e.g. an address. */
@Composable
fun ValueRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

enum class CheckState {
    OK,
    FAILED,
    RUNNING,
    PENDING,

    /** Could not be checked, e.g. HA unreachable: neither good nor a failure. */
    UNKNOWN,
}

/**
 * A checklist line: state icon, label, optional detail and a fix button when it fails. The button
 * sits next to the label while the label fits on one line beside it, else below everything; the
 * detail always gets the full width, so a long text does not break into a narrow column.
 */
@Composable
fun CheckRow(
    state: CheckState,
    label: String,
    detail: String? = null,
    fix: String? = null,
    onFix: () -> Unit = {},
) {
    Layout(
        content = {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { StateIcon(state) }
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (state == CheckState.PENDING) MaterialTheme.colorScheme.outline
                    else Color.Unspecified,
            )
            detail?.let {
                Text(
                    it,
                    Modifier.layoutId(DETAIL),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            fix?.let { FilledTonalButton(onClick = onFix, Modifier.layoutId(FIX)) { Text(it) } }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val (icon, title) = measurables
        val detailMeasurable = measurables.firstOrNull { it.layoutId == DETAIL }
        val fixMeasurable = measurables.firstOrNull { it.layoutId == FIX }
        val width = constraints.maxWidth
        val indent = 24.dp.roundToPx() + 16.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val textWidth = (width - indent).coerceAtLeast(0)
        val loose = Constraints(maxWidth = textWidth)
        val iconP = icon.measure(Constraints())
        val fixP = fixMeasurable?.measure(loose)
        val beside =
            fixP != null &&
                title.maxIntrinsicWidth(Constraints.Infinity) <= textWidth - fixP.width - gap
        val titleP =
            title.measure(loose.copy(maxWidth = textWidth - if (beside) fixP!!.width + gap else 0))
        val detailP = detailMeasurable?.measure(loose)
        val firstRow = if (beside) maxOf(titleP.height, fixP!!.height) else titleP.height
        val detailY = firstRow
        val belowY = detailY + (detailP?.height ?: 0) + if (fixP != null && !beside) gap else 0
        val height = belowY + if (fixP != null && !beside) fixP.height else 0
        layout(width, maxOf(height, iconP.height)) {
            val firstLine = if (beside) firstRow else minOf(titleP.height, iconP.height)
            iconP.place(0, (firstLine - iconP.height) / 2)
            titleP.place(indent, (firstRow - titleP.height) / 2)
            detailP?.place(indent, detailY)
            if (fixP != null) {
                if (beside) fixP.place(width - fixP.width, (firstRow - fixP.height) / 2)
                else fixP.place(indent, belowY)
            }
        }
    }
}

@Composable
private fun StateIcon(state: CheckState) =
    when (state) {
        CheckState.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        CheckState.OK ->
            Icon(
                painterResource(R.drawable.ic_check_circle),
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
        CheckState.FAILED ->
            Icon(painterResource(R.drawable.ic_error), null, tint = MaterialTheme.colorScheme.error)
        CheckState.UNKNOWN ->
            Icon(
                painterResource(R.drawable.ic_info),
                null,
                tint = MaterialTheme.colorScheme.outline,
            )
        CheckState.PENDING ->
            Box(
                Modifier.size(10.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
    }

private const val DETAIL = "detail"
private const val FIX = "fix"

fun check(ok: Boolean) = if (ok) CheckState.OK else CheckState.FAILED

/**
 * Asks before an action that cannot be undone, as a sheet from below: within thumb reach and
 * clearly part of the screen it came from. The confirm button names the action.
 */
@Composable
fun ConfirmSheet(
    title: String,
    text: String,
    confirm: String,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    // While the action runs, the sheet stays open and shows progress; the caller closes it
    busy: Boolean = false,
    closeOnConfirm: Boolean = true,
    // Whether waiting may be given up; not while something runs that must not stop halfway
    cancelWhileBusy: Boolean = false,
    // What is lost for good, emphasized above the confirm button
    warning: String? = null,
    onConfirm: () -> Unit,
) {
    Sheet(title, text, stringResource(R.string.cancel), onDismiss, busy && !cancelWhileBusy) { close
        ->
        warning?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = { if (closeOnConfirm) close(onConfirm) else onConfirm() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            colors =
                if (destructive)
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                else ButtonDefaults.buttonColors(),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(confirm)
            }
        }
    }
}

/**
 * The frame of every sheet: title, text, [content] and a last button that closes it ([dismiss]).
 * [content] gets `close`, which slides the sheet away before running what follows, so it never just
 * vanishes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(
    title: String,
    text: String?,
    dismiss: String,
    onDismiss: () -> Unit,
    busy: Boolean = false,
    content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit,
) {
    val state =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { !busy },
        )
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { state.hide() }.invokeOnCompletion { then() }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = state) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            text?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content(::close)
            OutlinedButton(
                onClick = { close(onDismiss) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(dismiss)
            }
        }
    }
}

/** Button text for something that opens in another app, with the arrow that says so. */
@Composable
fun RowScope.OpensElsewhere(text: String) {
    Text(text)
    Spacer(Modifier.size(8.dp))
    Icon(painterResource(R.drawable.ic_open_in_new), null, Modifier.size(18.dp))
}
