package de.rimuru.avertly.data.server

import org.junit.Assert.assertEquals
import org.junit.Test

class IntegrationLinksTest {
    private val base = "http://homeassistant.local:8123"

    @Test
    fun `the Marketplace link opens this repository on the user's own Home Assistant`() {
        assertEquals(
            "http://homeassistant.local:8123/_my_redirect/marketplace_repository" +
                "?owner=julian-piehl&repository=avertly&category=integration",
            IntegrationLinks.marketplace(base, "https://github.com/julian-piehl/avertly"),
        )
    }

    @Test
    fun `adding the integration starts its setup for the avertly domain`() {
        assertEquals(
            "http://homeassistant.local:8123/_my_redirect/config_flow_start?domain=avertly",
            IntegrationLinks.addIntegration(base),
        )
    }
}
