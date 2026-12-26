package de.rimuru.avertly.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import de.rimuru.avertly.R

/** Opens a web page in the browser; says so if there is none. */
fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_browser, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens a web page in a Custom Tab of the browser, never in an app that claims its address, e.g.
 * GitHub's bug form, which the GitHub app takes over without showing issue forms or the link's
 * filled-in fields. Back to [openUrl] once the GitHub app shows them itself
 * (docs/technical/system/bug-reports.md#in-the-app). Without a browser that has Custom Tabs, as
 * [openUrl].
 */
fun openInBrowser(context: Context, url: String) {
    // The browser by package, so Android doesn't hand the address to the app that claims it
    val browser = CustomTabsClient.getPackageName(context, null) ?: return openUrl(context, url)
    val tab = CustomTabsIntent.Builder().build().apply { intent.setPackage(browser) }
    try {
        tab.launchUrl(context, url.toUri())
    } catch (_: ActivityNotFoundException) {
        openUrl(context, url)
    }
}
