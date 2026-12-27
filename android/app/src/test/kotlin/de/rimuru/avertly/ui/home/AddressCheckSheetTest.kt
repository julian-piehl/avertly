package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.ui.common.AddressCheck
import de.rimuru.avertly.ui.common.AddressKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Addresses entered in the settings are checked before they are saved. */
@RunWith(AndroidJUnit4::class)
class AddressCheckSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    private var saved = 0
    private var cancelled = 0

    private fun show(check: AddressCheck) = compose.setContent {
        AddressCheckSheet(check, { saved++ }, { cancelled++ })
    }

    private fun button(id: Int) =
        compose.onNode(hasText(text(id)) and hasClickAction(), useUnmergedTree = false)

    @Test
    fun `while checking, nothing can be saved but waiting can be given up`() {
        show(AddressCheck(AddressKind.EXTERNAL, "https://ha.example"))

        // The button shows progress instead of its text
        compose.onNodeWithText(text(R.string.setup_server_testing)).assertExists()
        compose.onNodeWithText(text(R.string.address_save_anyway)).assertDoesNotExist()
        button(R.string.cancel).assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, cancelled)
    }

    @Test
    fun `a local address that does not answer may be saved anyway, with why`() {
        show(
            AddressCheck(
                AddressKind.INTERNAL,
                "http://10.0.0.99:8123",
                ConnectionResult.UNREACHABLE,
            )
        )

        compose.onNodeWithText(text(R.string.address_check_local)).assertExists()
        button(R.string.address_save_anyway).performClick()
        compose.waitForIdle()
        assertEquals(1, saved)
    }
}
