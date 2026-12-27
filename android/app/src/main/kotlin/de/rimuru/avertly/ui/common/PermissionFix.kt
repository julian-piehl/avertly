package de.rimuru.avertly.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R

/** What alarms need from Android and can be fixed from the app. */
enum class PermissionFix {
    NOTIFICATIONS,
    ALARM_CHANNELS,
    ALARM_SOUND,
    FULL_SCREEN,
    BATTERY,
    LOCAL_NETWORK,
}

/**
 * The fix for each [PermissionFix], the same in setup and on the status card. Where Android's page
 * alone does not tell what to change, a sheet explains it first; it is shown from here.
 */
@Composable
fun rememberPermissionFix(state: PermissionsState): (PermissionFix) -> Unit {
    val context = LocalContext.current
    val requestNotifications = rememberNotificationRequest(state::refresh)
    val requestLocalNetwork = rememberLocalNetworkRequest(state::refresh)
    var doNotDisturb by rememberSaveable { mutableStateOf(false) }
    if (doNotDisturb) {
        ConfirmSheet(
            stringResource(R.string.permission_alarm_sound_off),
            stringResource(R.string.do_not_disturb_steps),
            stringResource(R.string.open_settings),
            { doNotDisturb = false },
        ) {
            doNotDisturb = false
            SettingsIntents.openDoNotDisturb(context)
        }
    }
    return { fix ->
        when (fix) {
            PermissionFix.NOTIFICATIONS -> requestNotifications()
            PermissionFix.ALARM_CHANNELS ->
                context.startActivity(SettingsIntents.alarmChannel(context))
            PermissionFix.ALARM_SOUND -> doNotDisturb = true
            PermissionFix.FULL_SCREEN -> context.startActivity(SettingsIntents.fullScreen(context))
            PermissionFix.BATTERY ->
                context.startActivity(SettingsIntents.batteryExemption(context))
            PermissionFix.LOCAL_NETWORK -> requestLocalNetwork.request()
        }
    }
}
