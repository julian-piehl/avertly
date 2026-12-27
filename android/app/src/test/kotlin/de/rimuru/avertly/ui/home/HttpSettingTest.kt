package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** docs/technical/security.md#transport */
@RunWith(AndroidJUnit4::class)
class HttpSettingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    private val changes = mutableListOf<Boolean>()

    @Test
    fun `http everywhere takes effect only after the warning is confirmed`() {
        compose.setContent { HttpSetting(everywhere = false) { changes += it } }

        compose.onNodeWithText(text(R.string.http_everywhere_detail)).performClick()
        compose.onNodeWithText(text(R.string.http_always_warning)).assertExists()
        // Still shows what is in effect while the question is open
        compose.onNodeWithText(text(R.string.http_everywhere_detail)).assertIsNotSelected()
        assertEquals(emptyList<Boolean>(), changes)

        compose.onNodeWithText(text(R.string.http_always_confirm)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), changes)
    }

    @Test
    fun `cancelling the warning changes nothing`() {
        compose.setContent { HttpSetting(everywhere = false) { changes += it } }

        compose.onNodeWithText(text(R.string.http_everywhere_detail)).performClick()
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.http_always_warning)).assertDoesNotExist()
        assertEquals(emptyList<Boolean>(), changes)
    }
}
