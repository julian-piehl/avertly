package de.rimuru.avertly.data.health

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.server.AddressPolicy

/**
 * What the alarm path needs from the system, read by the self-test and the screens
 * (`ui.common.rememberPermissions`).
 */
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
