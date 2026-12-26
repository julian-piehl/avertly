package de.rimuru.avertly.ui.common

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.browser.customtabs.CustomTabsService
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class LinksTest {
    // Opened from a screen, as in the app
    private val context = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val started
        get() = shadowOf(context).nextStartedActivity

    @Test
    fun `a page for the browser goes to the browser, not to an app that claims the address`() {
        val service = ComponentName(BROWSER, "CustomTabs")
        val browser = ComponentName(BROWSER, "Browser")
        shadowOf(context.packageManager).apply {
            // A browser opens any web address, and offers Custom Tabs
            addActivityIfNotPresent(browser)
            addIntentFilterForActivity(
                browser,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addDataScheme("http")
                    addDataScheme("https")
                },
            )
            addServiceIfNotPresent(service)
            addIntentFilterForService(
                service,
                IntentFilter(CustomTabsService.ACTION_CUSTOM_TABS_CONNECTION),
            )
        }

        openInBrowser(context, URL)

        assertEquals(BROWSER, started.`package`)
    }

    @Test
    fun `without a browser that has Custom Tabs, any app may open it`() {
        openInBrowser(context, URL)

        val intent = started
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertNull(intent.`package`)
    }

    private companion object {
        const val BROWSER = "com.example.browser"
        const val URL = "https://github.com/julian-piehl/avertly/issues/new"
    }
}
