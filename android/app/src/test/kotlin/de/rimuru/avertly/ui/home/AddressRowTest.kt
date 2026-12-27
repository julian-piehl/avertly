package de.rimuru.avertly.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressOrigin
import de.rimuru.avertly.data.server.AddressSetting
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Going back to HA's address: docs/technical/system/login.md#login */
@RunWith(AndroidJUnit4::class)
class AddressRowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private var followed = 0
    private var reviewed = 0

    private fun show(
        setting: AddressSetting,
        origin: AddressOrigin?,
        proposed: Proposed? = null,
    ) = compose.setContent {
        AddressRow(
            "Internet",
            if (setting.manual) setting.own else setting.ha,
            origin,
            setting,
            setting.ha,
            onSave = {},
            onFollowHa = { followed++ },
            validate = { null },
            proposed = proposed,
            onReview = { reviewed++ },
        )
    }

    @Test
    fun `a changed address shows HA's and goes back to it`() {
        show(
            AddressSetting(ha = "https://ha.example", own = "https://mine.example", manual = true),
            AddressOrigin.ENTERED,
        )

        compose
            .onNodeWithText(text(R.string.address_entered_ha_has, "https://ha.example"))
            .assertExists()
        compose.onNodeWithContentDescription(text(R.string.addresses_use_ha)).performClick()
        assertEquals(1, followed)
    }

    @Test
    fun `an address from HA offers nothing to go back to`() {
        show(AddressSetting(ha = "https://ha.example"), AddressOrigin.HOME_ASSISTANT)

        compose.onNodeWithContentDescription(text(R.string.addresses_use_ha)).assertDoesNotExist()
    }

    @Test
    fun `an address waiting for the user's OK shows HA's new one and opens it`() {
        show(AddressSetting(), null, Proposed("https://new.example"))

        compose.onNodeWithText(text(R.string.address_not_in_ha)).assertDoesNotExist()
        compose
            .onNodeWithText(text(R.string.address_proposal_pending, "https://new.example"))
            .performClick()
        assertEquals(1, reviewed)
    }

    @Test
    fun `a declined address HA newly set stays unused, with HA's to go back to`() {
        show(AddressSetting(ha = "https://new.example", manual = true), null)

        compose
            .onNodeWithText(text(R.string.address_unused_ha_has, "https://new.example"))
            .assertExists()
        compose.onNodeWithContentDescription(text(R.string.addresses_use_ha)).assertExists()
    }
}
