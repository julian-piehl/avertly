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
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

/** One choice of several: a radio button, the title and what it means, if that needs saying. */
@Composable
fun ChoiceRow(title: String, detail: String?, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A label with its value, e.g. an address. */
@Composable
fun ValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }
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
    /** The fix opens another app or a web page, which the button's arrow says. */
    fixOpensElsewhere: Boolean = false,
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
            fix?.let {
                FilledTonalButton(onClick = onFix, Modifier.layoutId(FIX)) {
                    if (fixOpensElsewhere) OpensElsewhere(it) else Text(it)
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val indent = CHECK_ROW_INDENT.roundToPx()
        val gap = 8.dp.roundToPx()
        val text = Constraints(maxWidth = (width - indent).coerceAtLeast(0))
        val (icon, title) = measurables
        val iconP = icon.measure(Constraints())
        val fixP = measurables.find { it.layoutId == FIX }?.measure(text)
        val besideFix = fixP?.takeIf {
            title.maxIntrinsicWidth(Constraints.Infinity) <= text.maxWidth - it.width - gap
        }
        val belowFix = fixP?.takeIf { besideFix == null }
        val titleP =
            title.measure(text.copy(maxWidth = text.maxWidth - (besideFix?.width?.plus(gap) ?: 0)))
        val detailP = measurables.find { it.layoutId == DETAIL }?.measure(text)
        val top = maxOf(titleP.height, besideFix?.height ?: 0)
        val textBottom = top + (detailP?.height ?: 0)
        val height = belowFix?.let { textBottom + gap + it.height } ?: textBottom
        layout(width, maxOf(height, iconP.height)) {
            // Beside the button centered like the label; else on the label's first line, which
            // is as high as the icon
            iconP.place(0, if (besideFix != null) (top - iconP.height) / 2 else 0)
            titleP.place(indent, (top - titleP.height) / 2)
            detailP?.place(indent, top)
            besideFix?.place(width - besideFix.width, (top - besideFix.height) / 2)
            belowFix?.place(indent, textBottom + gap)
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

/** Where a [CheckRow]'s text starts: past the state icon. */
val CHECK_ROW_INDENT = 40.dp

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
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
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
