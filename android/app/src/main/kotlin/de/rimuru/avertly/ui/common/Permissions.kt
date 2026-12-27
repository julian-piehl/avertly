package de.rimuru.avertly.ui.common

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import de.rimuru.avertly.data.health.Permissions

object SettingsIntents {
    fun notifications(context: Context) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /** Straight to the alarm channel that is off, where its switch and sound are. */
    fun alarmChannel(context: Context) =
        Permissions.blockedAlarmChannel(context)?.let { id ->
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, id)
        } ?: notifications(context)

    fun fullScreen(context: Context) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context))
        } else {
            appDetails(context)
        }

    // Sideloaded alarm app; the direct exemption request is the point of this screen
    @SuppressLint("BatteryLife")
    fun batteryExemption(context: Context) =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context))

    /** Do Not Disturb, where alarms are let through; the sound settings where it is missing. */
    fun openDoNotDisturb(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    }

    fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

    private fun packageUri(context: Context) = "package:${context.packageName}".toUri()
}

/** How far the app may read the Wi-Fi name, which Android ties to location access. */
enum class LocationAccess {
    NONE,
    /** Approximate location only: not enough for the Wi-Fi name. */
    APPROXIMATE,
    /** Only while Avertly is open; pushes and background calls count as away. */
    WHILE_IN_USE,
    ALWAYS,
}

/**
 * Android reveals the Wi-Fi name only with precise location access and location turned on; in the
 * background only with "Allow all the time", which the Companion app requires for the same reason.
 */
object WifiAccess {
    val foreground =
        arrayOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        )

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    const val BACKGROUND = android.Manifest.permission.ACCESS_BACKGROUND_LOCATION

    fun read(context: Context): LocationAccess {
        fun has(permission: String) =
            androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        return when {
            !has(android.Manifest.permission.ACCESS_FINE_LOCATION) ->
                if (has(android.Manifest.permission.ACCESS_COARSE_LOCATION))
                    LocationAccess.APPROXIMATE
                else LocationAccess.NONE
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> LocationAccess.ALWAYS
            has(BACKGROUND) -> LocationAccess.ALWAYS
            else -> LocationAccess.WHILE_IN_USE
        }
    }

    /** The Wi-Fi name can be read right now, in the foreground. */
    fun granted(context: Context) = read(context) >= LocationAccess.WHILE_IN_USE

    fun locationOn(context: Context) =
        androidx.core.location.LocationManagerCompat.isLocationEnabled(
            context.getSystemService(android.location.LocationManager::class.java)
        )

    fun locationSettings() = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
}
