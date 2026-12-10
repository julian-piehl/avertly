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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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

/** A checklist line: state icon, label, optional detail and a fix button when it fails. */
@Composable
fun CheckRow(
    state: CheckState,
    label: String,
    detail: String? = null,
    fix: String? = null,
    onFix: () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (state) {
                CheckState.RUNNING ->
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                CheckState.OK ->
                    Icon(
                        painterResource(R.drawable.ic_check_circle),
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                CheckState.FAILED ->
                    Icon(
                        painterResource(R.drawable.ic_error),
                        null,
                        tint = MaterialTheme.colorScheme.error,
                    )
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
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (fix != null) FilledTonalButton(onClick = onFix) { Text(fix) }
    }
}

fun check(ok: Boolean) = if (ok) CheckState.OK else CheckState.FAILED

/** Asks before something that is hard to undo; the confirm button names the action. */
/**
 * Asks before an action that cannot be undone, as a sheet from below: within thumb reach and
 * clearly part of the screen it came from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmSheet(
    title: String,
    text: String,
    confirm: String,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slides away first, then reports, so the sheet never just vanishes
    fun close(then: () -> Unit) {
        scope.launch { state.hide() }.invokeOnCompletion { then() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { close(onConfirm) },
                modifier = Modifier.fillMaxWidth(),
                colors =
                    if (destructive)
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    else ButtonDefaults.buttonColors(),
            ) {
                Text(confirm)
            }
            OutlinedButton(onClick = { close(onDismiss) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

/** A warning inside a card, before a setting takes effect: no popup, the context stays visible. */
@Composable
fun InlineWarning(text: String, confirm: String, onCancel: () -> Unit, onConfirm: () -> Unit) {
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Icon(painterResource(R.drawable.ic_error), null)
                Text(
                    text,
                    Modifier.padding(start = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                // In the warning's own color: blue on red would be hard to read
                val colors =
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                TextButton(onClick = onCancel, colors = colors) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(onClick = onConfirm, colors = colors) { Text(confirm) }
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
