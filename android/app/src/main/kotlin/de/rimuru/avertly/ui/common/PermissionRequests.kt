package de.rimuru.avertly.ui.common

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * Asks for a runtime permission. Android stops showing its dialog after the second denial; then
 * [blocked] turns true and [request] opens the app settings instead, so a button never does
 * nothing.
 */
class PermissionRequest(val blocked: Boolean, val request: () -> Unit)

@Composable
fun rememberPermissionRequest(
    permissions: Array<String>,
    settings: (Context) -> Intent = SettingsIntents::appDetails,
    onResult: () -> Unit,
): PermissionRequest {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    // The user may have changed the permission there, e.g. to "Ask every time"
    var inSettings by rememberSaveable { mutableStateOf(false) }
    fun openSettings() {
        inSettings = true
        context.startActivity(settings(context))
    }
    LifecycleResumeEffect(Unit) {
        if (inSettings) blocked = false
        onPauseOrDispose {}
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            result ->
            val denied = result.filterValues { !it }.keys
            blocked = denied.isNotEmpty() && denied.none { activity?.rationale(it) == true }
            // Still blocked after a visit to the settings: Android showed no dialog, so go back
            // there
            if (blocked && inSettings) openSettings() else inSettings = false
            onResult()
        }
    return PermissionRequest(blocked) {
        if (blocked) openSettings() else launcher.launch(permissions)
    }
}

private fun Activity.rationale(permission: String) =
    shouldShowRequestPermissionRationale(permission)

/**
 * Location for the Wi-Fi name: first while in use, then "Allow all the time" as a separate step.
 */
class LocationRequest(
    val access: LocationAccess,
    val locationOn: Boolean,
    val blocked: Boolean,
    val next: () -> Unit,
)

@Composable
fun rememberLocationRequest(onChange: () -> Unit = {}): LocationRequest {
    val context = LocalContext.current
    var access by rememberSaveable { mutableStateOf(WifiAccess.read(context)) }
    var locationOn by rememberSaveable { mutableStateOf(WifiAccess.locationOn(context)) }
    fun reread() {
        access = WifiAccess.read(context)
        locationOn = WifiAccess.locationOn(context)
        onChange()
    }
    LifecycleResumeEffect(Unit) {
        reread()
        onPauseOrDispose {}
    }
    val foreground = rememberPermissionRequest(WifiAccess.foreground, onResult = ::reread)
    val background =
        rememberPermissionRequest(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) arrayOf(WifiAccess.BACKGROUND)
            else emptyArray(),
            onResult = ::reread,
        )
    val step =
        when {
            access < LocationAccess.WHILE_IN_USE -> foreground
            else -> background
        }
    return LocationRequest(access, locationOn, step.blocked) {
        when {
            access < LocationAccess.WHILE_IN_USE -> foreground.request()
            !locationOn -> context.startActivity(WifiAccess.locationSettings())
            access == LocationAccess.WHILE_IN_USE -> background.request()
        }
    }
}

/** Android 13+ asks for notifications at runtime; before, only the settings can change it. */
@Composable
fun rememberNotificationRequest(onResult: () -> Unit): () -> Unit {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return { context.startActivity(SettingsIntents.notifications(context)) }
    }
    return rememberPermissionRequest(
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            SettingsIntents::notifications,
            onResult,
        )
        .request
}

fun Context.openAppSettings() = startActivity(SettingsIntents.appDetails(this))
