package de.rimuru.avertly.ui.setup

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** What the alarm path needs from the system, checked on every return to the setup screen. */
data class Permissions(
    val notifications: Boolean,
    val fullScreen: Boolean,
    val batteryExempt: Boolean,
) {
    companion object {
        fun read(context: Context) =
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
            )
    }
}

object SettingsIntents {
    fun notifications(context: Context) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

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

    fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

    private fun packageUri(context: Context) = Uri.parse("package:${context.packageName}")
}
