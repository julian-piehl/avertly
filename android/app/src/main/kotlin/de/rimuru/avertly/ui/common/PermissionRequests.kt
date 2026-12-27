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
import de.rimuru.avertly.data.health.LocalNetworkAccess

/**
 * Asks for a runtime permission. Android stops showing its dialog after the second denial; then
 * [blocked] turns true and [request] opens the app settings instead, so a button never does
 * nothing. It stays so after a visit to the settings that granted nothing, so the button keeps
 * saying what it does; granting there moves the caller on to its next step.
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
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            result ->
            val denied = result.filterValues { !it }.keys
            blocked = denied.isNotEmpty() && denied.none { activity?.rationale(it) == true }
            onResult()
        }
    return PermissionRequest(blocked) {
        if (blocked) context.startActivity(settings(context)) else launcher.launch(permissions)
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
) {
    /** Android tells the current Wi-Fi's name: precise location while in use, and location on. */
    val canNameWifi: Boolean
        get() = access >= LocationAccess.WHILE_IN_USE && locationOn
}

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

/** Android 17+ asks for local network access at runtime, as "Nearby devices". */
@Composable
fun rememberLocalNetworkRequest(onResult: () -> Unit): PermissionRequest =
    rememberPermissionRequest(LocalNetworkAccess.PERMISSIONS, onResult = onResult)
