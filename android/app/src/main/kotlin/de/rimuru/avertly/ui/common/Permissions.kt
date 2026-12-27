package de.rimuru.avertly.ui.common

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.server.AddressPolicy

/** What the alarm path needs from the system; see [rememberPermissions]. */
data class Permissions(
    val notifications: Boolean,
    val fullScreen: Boolean,
    val batteryExempt: Boolean,
    /** The channels alarms ring and show through are neither off nor turned down by the user. */
    val alarmChannels: Boolean = true,
    /**
     * Do Not Disturb lets alarms through: Total silence or a mode that blocks alarms mutes the
     * alarm stream for every app, whatever its volume, and there is no way around it.
     */
    val alarmSound: Boolean = true,
    /** Home Assistant's local address can be reached, see [LocalNetworkAccess]. */
    val localNetwork: Boolean = true,
) {
    companion object {
        /** [localNetworkNeeded]: an address in use is local ([AddressPolicy.needsLocalNetwork]). */
        fun read(context: Context, localNetworkNeeded: Boolean) =
            Permissions(
                notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                fullScreen =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                        context
                            .getSystemService(NotificationManager::class.java)
                            .canUseFullScreenIntent(),
                batteryExempt =
                    context
                        .getSystemService(PowerManager::class.java)
                        .isIgnoringBatteryOptimizations(context.packageName),
                alarmChannels = blockedAlarmChannel(context) == null,
                alarmSound =
                    !context
                        .getSystemService(AudioManager::class.java)
                        .isStreamMute(AudioManager.STREAM_ALARM),
                localNetwork = !localNetworkNeeded || LocalNetworkAccess.granted(context),
            )

        /** The first channel alarms need that the user turned off or down, if any. */
        fun blockedAlarmChannel(context: Context): String? {
            val manager = context.getSystemService(NotificationManager::class.java)
            return ALARM_CHANNELS.firstOrNull { id ->
                val channel = manager.getNotificationChannel(id) ?: return@firstOrNull false
                // High importance carries the full-screen alarm; the fallback rings itself
                channel.importance < NotificationManager.IMPORTANCE_HIGH ||
                    id in FALLBACK_CHANNELS && channel.sound == null
            }
        }

        private val FALLBACK_CHANNELS =
            listOf(AlarmNotifications.CHANNEL_FALLBACK, AlarmNotifications.CHANNEL_ALERT_FALLBACK)

        private val ALARM_CHANNELS =
            listOf(
                AlarmNotifications.CHANNEL_ALARM,
                AlarmNotifications.CHANNEL_ALERT,
            ) + FALLBACK_CHANNELS
    }
}

/**
 * Android 17 blocks an app targeting it from the local network without this permission, shown as
 * "Nearby devices"; connections there then time out. Before, every app may.
 */
object LocalNetworkAccess {
    val PERMISSIONS =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN)
            arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK)
        else emptyArray()

    fun granted(context: Context) = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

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
