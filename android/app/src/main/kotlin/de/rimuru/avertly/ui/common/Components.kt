package de.rimuru.avertly.ui.common

import android.content.Intent
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.rimuru.avertly.R

/** Position in the setup, shown as a progress bar. */
data class StepProgress(val current: Int, val total: Int)

/**
 * One setup step after the Companion app's onboarding: progress on top, a large icon, title and
 * explanation, the step's content, and the actions at the bottom.
 */
@Composable
fun StepLayout(
    @DrawableRes icon: Int,
    title: String,
    text: String?,
    primary: String?,
    onPrimary: () -> Unit,
    progress: StepProgress? = null,
    onBack: (() -> Unit)? = null,
    primaryEnabled: Boolean = true,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Scaffold { padding ->
        Column(
            // imePadding: the keyboard shrinks the area instead of the field fighting to stay
            // visible
            Modifier.fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_back),
                            stringResource(R.string.back),
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.current.toFloat() / progress.total },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        stringResource(R.string.step_of, progress.current, progress.total),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.size(16.dp))
                IconBadge(icon)
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                text?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                secondary?.let { TextButton(onClick = onSecondary) { Text(it) } }
                Spacer(Modifier.weight(1f))
                primary?.let { Button(onClick = onPrimary, enabled = primaryEnabled) { Text(it) } }
            }
        }
    }
}

/** A large icon in a tinted circle, the visual anchor of a step. */
@Composable
fun IconBadge(@DrawableRes icon: Int, size: Int = 80) {
    Box(
        Modifier.size(size.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            null,
            Modifier.size((size / 2).dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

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

/** A settings page with a top bar and back arrow. */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    PageScaffold(title, onBack, actions) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** The top bar and back arrow of [Page], for content that scrolls by itself, e.g. a lazy list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                actions = actions,
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_back),
                                stringResource(R.string.back),
                            )
                        }
                    }
                },
            )
        },
        content = content,
    )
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

/** What alarms need from Android, re-read whenever the screen comes back; each with its fix. */
@Composable
fun PermissionChecklist() {
    val context = LocalContext.current
    var permissions by remember { mutableStateOf(Permissions.read(context)) }
    LifecycleResumeEffect(Unit) {
        permissions = Permissions.read(context)
        onPauseOrDispose {}
    }
    val requestNotifications = rememberNotificationRequest {
        permissions = Permissions.read(context)
    }
    val open: (Intent) -> Unit = { context.startActivity(it) }
    val fix = stringResource(R.string.fix)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CheckRow(
            check(permissions.notifications),
            stringResource(R.string.permission_notifications),
            stringResource(R.string.permission_notifications_detail),
            fix.takeUnless { permissions.notifications },
            requestNotifications,
        )
        CheckRow(
            check(permissions.fullScreen),
            stringResource(R.string.permission_full_screen),
            stringResource(R.string.permission_full_screen_detail),
            fix.takeUnless { permissions.fullScreen },
        ) {
            open(SettingsIntents.fullScreen(context))
        }
        CheckRow(
            check(permissions.batteryExempt),
            stringResource(R.string.permission_battery),
            stringResource(R.string.permission_battery_detail),
            fix.takeUnless { permissions.batteryExempt },
        ) {
            open(SettingsIntents.batteryExemption(context))
        }
        manufacturerHint()?.let { hint ->
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { open(SettingsIntents.appDetails(context)) }) {
                Text(stringResource(R.string.open_app_settings))
            }
        }
    }
}

private fun manufacturerHint(): Int? =
    when (Build.MANUFACTURER.lowercase()) {
        "xiaomi",
        "redmi",
        "poco" -> R.string.hint_xiaomi
        "samsung" -> R.string.hint_samsung
        else -> null
    }

/** Asks before something that is hard to undo; the confirm button names the action. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
