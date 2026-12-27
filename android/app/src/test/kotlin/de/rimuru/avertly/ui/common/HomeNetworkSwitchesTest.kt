package de.rimuru.avertly.ui.common

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressSetting
import de.rimuru.avertly.data.server.ServerConfig
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** VPN as home network with an http address: docs/technical/security.md#transport. */
@RunWith(AndroidJUnit4::class)
class HomeNetworkSwitchesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    private val vpn = mutableListOf<Boolean>()

    private fun show(config: ServerConfig) = compose.setContent {
        HomeNetworkSwitches(config, {}, { vpn += it })
    }

    @Test
    fun `with an http address the VPN counts only after the warning is confirmed`() {
        show(ServerConfig(internal = AddressSetting(ha = "http://192.168.1.2:8123")))

        compose.onNodeWithText(text(R.string.home_vpn_detail)).performClick()
        compose.onNodeWithText(text(R.string.home_vpn_warning)).assertExists()
        // Stays off while the question is open
        compose.onNodeWithText(text(R.string.home_vpn_detail)).assertIsOff()
        assertEquals(emptyList<Boolean>(), vpn)

        compose.onNodeWithText(text(R.string.turn_on)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), vpn)
    }

    @Test
    fun `with https addresses the VPN switch needs no warning`() {
        show(ServerConfig(external = AddressSetting(ha = "https://ha.example")))

        compose.onNodeWithText(text(R.string.home_vpn)).performClick()
        compose.onNodeWithText(text(R.string.home_vpn_warning)).assertDoesNotExist()
        assertEquals(listOf(true), vpn)
    }
}
