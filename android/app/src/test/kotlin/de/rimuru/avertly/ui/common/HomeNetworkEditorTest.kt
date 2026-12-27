package de.rimuru.avertly.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Why the Wi-Fi field is empty: docs/technical/system/login.md#login */
@RunWith(AndroidJUnit4::class)
class HomeNetworkEditorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun `without location access the field says why the current Wi-Fi is not suggested`() {
        compose.setContent { HomeNetworkEditor(emptySet(), null, {}, {}, canSuggest = false) }

        compose.onNodeWithText(text(R.string.home_network_no_suggestion)).assertExists()
    }

    @Test
    fun `with location access there is nothing to explain`() {
        compose.setContent { HomeNetworkEditor(emptySet(), null, {}, {}, canSuggest = true) }

        compose.onNodeWithText(text(R.string.home_network_no_suggestion)).assertDoesNotExist()
    }
}
