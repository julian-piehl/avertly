package de.rimuru.avertly.devtools

import android.app.UiModeManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Light or dark in the development build: docs/technical/development/dev-app.md#dev-tools. */
@RunWith(AndroidJUnit4::class)
class AppearanceTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun `follows the device until a choice is made`() {
        assertEquals(ThemeChoice.DEVICE, Appearance(context).theme)
    }

    @Test
    fun `a choice switches the app's night mode and is kept for a new start`() {
        Appearance(context).set(ThemeChoice.DARK)

        assertEquals(ThemeChoice.DARK, Appearance(context).theme)
        assertEquals(
            UiModeManager.MODE_NIGHT_YES,
            shadowOf(context.getSystemService(UiModeManager::class.java)).applicationNightMode,
        )
    }
}
