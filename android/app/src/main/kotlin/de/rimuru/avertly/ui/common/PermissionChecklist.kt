package de.rimuru.avertly.ui.common

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import de.rimuru.avertly.data.health.LocalNetworkAccess
import de.rimuru.avertly.data.health.Permissions
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.CompanionApp

/** [Permissions] as last read; [refresh] after a request answered inside the app. */
@Stable
class PermissionsState(private val context: Context, private val localNetworkNeeded: Boolean) {
    var current by mutableStateOf(Permissions.read(context, localNetworkNeeded))
        private set

    /** How many of them alarms are missing. */
    val missing: Int
        get() =
            with(current) {
                    listOf(
                        notifications,
                        fullScreen,
                        batteryExempt,
                        alarmChannels,
                        alarmSound,
                        localNetwork,
                    )
                }
                .count { !it }

    fun refresh() {
        current = Permissions.read(context, localNetworkNeeded)
    }
}

/**
 * What alarms need from Android, read again whenever the screen comes back. [localNetworkNeeded]:
 * see [AddressPolicy.needsLocalNetwork].
 */
@Composable
fun rememberPermissions(localNetworkNeeded: Boolean): PermissionsState {
    val context = LocalContext.current
    val state =
        remember(context, localNetworkNeeded) { PermissionsState(context, localNetworkNeeded) }
    LifecycleResumeEffect(state) {
        state.refresh()
        onPauseOrDispose {}
    }
    return state
}

/** Everything alarms need from Android, each with its fix; local network access only if needed. */
@Composable
fun PermissionChecklist(localNetworkNeeded: Boolean) {
    val context = LocalContext.current
    val state = rememberPermissions(localNetworkNeeded)
    val permissions = state.current
    val fixIt = rememberPermissionFix(state)
    val fix = stringResource(R.string.fix)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CheckRow(
            check(permissions.notifications),
            stringResource(R.string.permission_notifications),
            stringResource(R.string.permission_notifications_detail),
            fix.takeUnless { permissions.notifications },
        ) {
            fixIt(PermissionFix.NOTIFICATIONS)
        }
        CheckRow(
            check(permissions.alarmChannels),
            stringResource(R.string.permission_alarm_categories),
            stringResource(R.string.permission_alarm_categories_detail),
            fix.takeUnless { permissions.alarmChannels },
        ) {
            fixIt(PermissionFix.ALARM_CHANNELS)
        }
        CheckRow(
            check(permissions.alarmSound),
            stringResource(R.string.permission_alarm_sound),
            stringResource(R.string.permission_alarm_sound_detail),
            fix.takeUnless { permissions.alarmSound },
        ) {
            fixIt(PermissionFix.ALARM_SOUND)
        }
        CheckRow(
            check(permissions.fullScreen),
            stringResource(R.string.permission_full_screen),
            stringResource(R.string.permission_full_screen_detail),
            fix.takeUnless { permissions.fullScreen },
        ) {
            fixIt(PermissionFix.FULL_SCREEN)
        }
        CheckRow(
            check(permissions.batteryExempt),
            stringResource(R.string.permission_battery),
            stringResource(R.string.permission_battery_detail),
            fix.takeUnless { permissions.batteryExempt },
        ) {
            fixIt(PermissionFix.BATTERY)
        }
        if (localNetworkNeeded && LocalNetworkAccess.PERMISSIONS.isNotEmpty()) {
            CheckRow(
                check(permissions.localNetwork),
                stringResource(R.string.permission_local_network),
                stringResource(R.string.permission_local_network_detail),
                fix.takeUnless { permissions.localNetwork },
            ) {
                fixIt(PermissionFix.LOCAL_NETWORK)
            }
        }
        // Alarms come through the Companion app: listed only while it needs something, as it is
        // another app
        val companion = rememberCompanionHealth()
        if (rememberCompanionPackage() != null) {
            if (!companion.pushServiceReady) {
                CheckRow(
                    check(false),
                    stringResource(R.string.issue_push_service),
                    stringResource(R.string.issue_push_service_detail),
                    stringResource(R.string.push_service_settings),
                ) {
                    context.startActivity(CompanionApp.pushServiceSettingsIntent())
                }
            }
            if (!companion.batteryExempt) {
                CheckRow(
                    check(false),
                    stringResource(R.string.issue_companion_battery),
                    stringResource(R.string.issue_companion_battery_detail),
                    stringResource(R.string.companion_settings),
                ) {
                    CompanionApp.settingsIntent(context)?.let(context::startActivity)
                }
            }
        }
        DeviceHints()
    }
}

/**
 * What Android cannot tell: manufacturers that put apps to sleep or keep them from starting in the
 * background (dontkillmyapp.com), and the Companion app's minimal version, which needs its own
 * connection. Each with buttons to the settings of both apps, as both must be allowed.
 */
@Composable
private fun DeviceHints() {
    val context = LocalContext.current
    val companion = rememberCompanionPackage()
    val hints =
        listOfNotNull(
            manufacturerHint(),
            R.string.hint_companion_minimal.takeIf { companion == CompanionApp.MINIMAL_PACKAGE },
        )
    if (hints.isEmpty()) return
    hints.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { context.startActivity(SettingsIntents.appDetails(context)) }) {
            Text(stringResource(R.string.avertly_settings))
        }
        if (companion != null) {
            OutlinedButton(
                onClick = { CompanionApp.settingsIntent(context)?.let(context::startActivity) }
            ) {
                Text(stringResource(R.string.companion_settings))
            }
        }
    }
}

/** By manufacturer, as their Android versions add their own limits; brands share their maker's. */
private fun manufacturerHint(): Int? =
    when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> R.string.hint_samsung
        "xiaomi",
        "redmi",
        "poco" -> R.string.hint_xiaomi
        "oneplus",
        "oppo",
        "realme" -> R.string.hint_coloros
        "huawei",
        "honor" -> R.string.hint_huawei
        "vivo",
        "iqoo" -> R.string.hint_vivo
        "motorola" -> R.string.hint_motorola
        else -> null
    }
