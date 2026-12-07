package de.rimuru.avertly.data.server

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens Home Assistant in the Companion app, on the right server if several are set up there. */
object CompanionApp {
    private val PACKAGES =
        listOf("io.homeassistant.companion.android", "io.homeassistant.companion.android.minimal")

    fun installedPackage(context: Context): String? = PACKAGES.firstOrNull {
        context.packageManager.getLaunchIntentForPackage(it) != null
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
