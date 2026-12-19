package de.rimuru.avertly.data.server

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri

/**
 * The Home Assistant Companion app, which alarms come through: whether it is installed, where to
 * get it, and opening Home Assistant in it on the right server if several are set up there.
 */
object CompanionApp {
    private const val STORE_PACKAGE = "io.homeassistant.companion.android"
    /** The version without Google Play services, e.g. from F-Droid. */
    const val MINIMAL_PACKAGE = "io.homeassistant.companion.android.minimal"
    val PACKAGES = listOf(STORE_PACKAGE, MINIMAL_PACKAGE)
    /** Delivers the Play Store version's pushes; the minimal version has its own connection. */
    private const val PLAY_SERVICES = "com.google.android.gms"

    fun installedPackage(context: Context): String? = PACKAGES.firstOrNull {
        context.packageManager.getLaunchIntentForPackage(it) != null
    }

    /**
     * Whether the installed Companion app is in Android's stopped state, e.g. after "Force stop":
     * Google Play services then drops every push to it, alarms included, until it is opened again.
     */
    fun stopped(context: Context): Boolean {
        val packageName = installedPackage(context) ?: return false
        return try {
            context.packageManager.getApplicationInfo(packageName, 0).flags and
                ApplicationInfo.FLAG_STOPPED != 0
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * Whether Android lets the installed Companion app run in the background without battery
     * optimization; it may otherwise hold back the pushes alarms come with. True without one, which
     * is a problem of its own.
     */
    fun batteryExempt(context: Context): Boolean {
        val packageName = installedPackage(context) ?: return true
        return exempt(context, packageName)
    }

    /**
     * Whether the push service of the Companion app's Play Store version, Google Play services, is
     * installed and exempt from battery optimization. Devices with Google ship it exempt; on
     * GrapheneOS it is optional ("sandboxed Google Play") and needs the exemption by hand. True for
     * the minimal version, which does not use it.
     */
    fun pushServiceReady(context: Context): Boolean {
        if (installedPackage(context) != STORE_PACKAGE) return true
        val installed =
            try {
                context.packageManager.getApplicationInfo(PLAY_SERVICES, 0).enabled
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        return installed && exempt(context, PLAY_SERVICES)
    }

    private fun exempt(context: Context, packageName: String) =
        context
            .getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(packageName)

    /** The installed Companion app's settings page, where its battery usage is set. */
    fun settingsIntent(context: Context): Intent? = installedPackage(context)?.let { details(it) }

    /** Google Play services' settings page, where its battery usage is set. */
    fun pushServiceSettingsIntent(): Intent = details(PLAY_SERVICES)

    private fun details(packageName: String) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens the Companion app, which takes it out of the stopped state. */
    fun launchIntent(context: Context): Intent? =
        installedPackage(context)?.let { context.packageManager.getLaunchIntentForPackage(it) }

    /** Its Play Store page, in the Play Store app if there is one, else in the browser. */
    fun storeIntent(context: Context): Intent {
        val market =
            Intent(Intent.ACTION_VIEW, "market://details?id=$STORE_PACKAGE".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (market.resolveActivity(context.packageManager) != null) market
        else
            Intent(
                    Intent.ACTION_VIEW,
                    "https://play.google.com/store/apps/details?id=$STORE_PACKAGE".toUri(),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * `server` matches the Companion app's server name; with a single server it is ignored, and a
     * name that matches no server makes the Companion app show its server picker.
     */
    fun openIntent(packageName: String, serverName: String?, path: String = ""): Intent {
        val uri = Uri.Builder().scheme("homeassistant").authority("navigate").path(path)
        serverName?.let { uri.appendQueryParameter("server", it) }
        return Intent(Intent.ACTION_VIEW, uri.build())
            .setPackage(packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
