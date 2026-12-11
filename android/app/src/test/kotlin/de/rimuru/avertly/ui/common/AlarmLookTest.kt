package de.rimuru.avertly.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Which icon and color an alarm shows: docs/technical/architecture.md#alarm-look. */
class AlarmLookTest {
    @Test
    fun `an mdi icon is drawn from the catalog`() {
        assertEquals("fire", alarmIcon("mdi:fire")?.name)
    }

    @Test
    fun `an icon the app cannot draw falls back to the level's`() {
        listOf("mdi:no-such-icon", "hass:fire", "fire", "", null).forEach {
            assertNull(it, alarmIcon(it))
        }
    }

    @Test
    fun `a color the app does not know falls back to the level's`() {
        assertNotNull(alarmPalette("black"))
        // Left out on purpose, or newer than this app
        listOf("white", "primary", "ultraviolet", null).forEach { assertNull(it, alarmPalette(it)) }
    }
}
