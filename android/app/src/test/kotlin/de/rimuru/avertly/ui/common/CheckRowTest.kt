package de.rimuru.avertly.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * A long text must not squeeze into a narrow column next to the fix button. Native graphics, since
 * the default measures text far too narrow.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CheckRowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val detail = "Avertly needs the precise location to recognize the home Wi-Fi."

    private fun show(label: String) = compose.setContent {
        androidx.compose.foundation.layout.Box(Modifier.width(360.dp)) {
            CheckRow(CheckState.FAILED, label, detail, "Fix")
        }
    }

    @Test
    fun `a short label keeps the button beside it, the detail goes below both`() {
        show("Location")

        val label = compose.onNodeWithText("Location").getBoundsInRoot()
        val fix = compose.onNodeWithText("Fix").getBoundsInRoot()
        val text = compose.onNodeWithText(detail).getBoundsInRoot()
        assertTrue(fix.left > label.right)
        assertTrue(fix.top < label.bottom)
        assertTrue(text.top >= fix.bottom)
    }

    @Test
    fun `a label too long for one line beside the button puts the button below the detail`() {
        show("Not signed in. Sign in again to keep acknowledgements reaching Home Assistant.")

        val fix = compose.onNodeWithText("Fix").getBoundsInRoot()
        val text = compose.onNodeWithText(detail).getBoundsInRoot()
        assertTrue(fix.top >= text.bottom)
    }
}
