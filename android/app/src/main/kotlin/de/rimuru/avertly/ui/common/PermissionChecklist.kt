package de.rimuru.avertly.ui.common

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.rimuru.avertly.R

/** [Permissions] as last read; [refresh] after a request answered inside the app. */
@Stable
class PermissionsState(private val context: Context) {
    var current by mutableStateOf(Permissions.read(context))
        private set

    /** How many of them alarms are missing. */
    val missing: Int
        get() =
            with(current) {
                    listOf(notifications, fullScreen, batteryExempt, alarmChannels, alarmSound)
                }
                .count { !it }

    fun refresh() {
        current = Permissions.read(context)
    }
}

/** What alarms need from Android, read again whenever the screen comes back. */
@Composable
fun rememberPermissions(): PermissionsState {
    val context = LocalContext.current
    val state = remember(context) { PermissionsState(context) }
    LifecycleResumeEffect(state) {
        state.refresh()
        onPauseOrDispose {}
    }
    return state
}

/** Everything alarms need from Android, each with its fix. */
@Composable
fun PermissionChecklist() {
    val context = LocalContext.current
    val state = rememberPermissions()
    val permissions = state.current
    val requestNotifications = rememberNotificationRequest(state::refresh)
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
            check(permissions.alarmChannels),
            stringResource(R.string.permission_alarm_categories),
            stringResource(R.string.permission_alarm_categories_detail),
            fix.takeUnless { permissions.alarmChannels },
        ) {
            context.startActivity(SettingsIntents.notifications(context))
        }
        CheckRow(
            check(permissions.alarmSound),
            stringResource(R.string.permission_alarm_sound),
            stringResource(R.string.permission_alarm_sound_detail),
            fix.takeUnless { permissions.alarmSound },
        ) {
            SettingsIntents.openDoNotDisturb(context)
        }
        CheckRow(
            check(permissions.fullScreen),
            stringResource(R.string.permission_full_screen),
            stringResource(R.string.permission_full_screen_detail),
            fix.takeUnless { permissions.fullScreen },
        ) {
            context.startActivity(SettingsIntents.fullScreen(context))
        }
        CheckRow(
            check(permissions.batteryExempt),
            stringResource(R.string.permission_battery),
            stringResource(R.string.permission_battery_detail),
            fix.takeUnless { permissions.batteryExempt },
        ) {
            context.startActivity(SettingsIntents.batteryExemption(context))
        }
        manufacturerHint()?.let { hint ->
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = { context.startActivity(SettingsIntents.appDetails(context)) }
            ) {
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
