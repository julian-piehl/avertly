package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The cat behind the About page's version: docs/technical/app/screens.md#about. */
@RunWith(AndroidJUnit4::class)
class CatPeekTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the seventh quick tap brings the cat`() {
        compose.setContent {
            CatPeek { onTap, target -> Text("Version", target.clickable(onClick = onTap)) }
        }
        repeat(6) { compose.onNodeWithText("Version").performClick() }
        compose.onNodeWithTag(CAT_TAG).assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Version").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(CAT_TAG).assertExists()
    }
}
