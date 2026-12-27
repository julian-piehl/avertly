package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The status card stays small however many problems there are. */
@RunWith(AndroidJUnit4::class)
class StatusCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `only the first problem is shown until the others are asked for`() {
        val issues = listOf("First", "Second", "Third").map { Issue(it, "$it detail", "Fix") {} }
        compose.setContent { StatusCard(issues, false, null, null) {} }

        compose.onNodeWithText("First").assertExists()
        compose.onNodeWithText("Second").assertDoesNotExist()
        val more =
            compose.activity.resources.getQuantityString(R.plurals.status_more_problems, 2, 2)
        compose.onNodeWithText(more).performClick()
        compose.onNodeWithText("Second").assertExists()
        compose.onNodeWithText("Third").assertExists()
    }
}
