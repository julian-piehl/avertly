package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The licenses page: docs/technical/app/README.md#licenses-of-bundled-libraries. */
@RunWith(AndroidJUnit4::class)
class LicensesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a tapped library shows its full license text`() {
        compose.setContent { LicensesScreen(onBack = {}) }
        // The list is there before the libraries, which load in the background
        compose.waitUntil(5_000) {
            try {
                compose.onNode(hasScrollAction()).performScrollToNode(hasText("okhttp"))
                true
            } catch (_: AssertionError) {
                false
            }
        }
        compose.onNodeWithText("okhttp").performClick()
        compose.onNodeWithText("TERMS AND CONDITIONS FOR USE", substring = true).assertExists()
    }
}
