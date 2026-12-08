package de.rimuru.avertly.data.server

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/**
 * The Home Assistant Companion app, which alarms come through: whether it is installed, where to
 * get it, and opening Home Assistant in it on the right server if several are set up there.
 */
object CompanionApp {
    private const val STORE_PACKAGE = "io.homeassistant.companion.android"
    val PACKAGES =
        listOf("io.homeassistant.companion.android", "io.homeassistant.companion.android.minimal")

    fun installedPackage(context: Context): String? = PACKAGES.firstOrNull {
        context.packageManager.getLaunchIntentForPackage(it) != null
    }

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
