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
        assertEquals(ThemeChoice.DEVICE, Appearance(context).theme.value)
    }

    @Test
    fun `a choice switches the app's night mode and is kept for a new start`() {
        Appearance(context).set(ThemeChoice.DARK)

        assertEquals(ThemeChoice.DARK, Appearance(context).theme.value)
        assertEquals(
            UiModeManager.MODE_NIGHT_YES,
            shadowOf(context.getSystemService(UiModeManager::class.java)).applicationNightMode,
        )
    }

    /** On a dark device, dark changes nothing on screen, so nothing recreates the menu. */
    @Test
    fun `a choice shows at once, also when the screen stays as it is`() {
        val appearance = Appearance(context)

        appearance.set(ThemeChoice.DARK)

        assertEquals(ThemeChoice.DARK, appearance.theme.value)
    }
}
