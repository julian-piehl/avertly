package de.rimuru.avertly.devtools

import de.rimuru.avertly.ui.alarm.AlarmViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The alarm screen's preview: docs/technical/development/dev-app.md#preview-alarm-screen. */
class AlarmPresetTest {
    @Test
    fun `every preset shows on the alarm screen, in the chosen color`() {
        for (preset in AlarmPreset.entries) {
            val alarms = preset.alarms("teal", now = 1_000_000)
            val review = alarms.find { it.acknowledged }?.alarmId
            assertTrue(preset.name, AlarmViewModel.pages(alarms, review).isNotEmpty())
            assertTrue(preset.name, alarms.all { it.content.color == "teal" })
        }
    }

    @Test
    fun `two alarms give two pages`() {
        assertEquals(2, AlarmViewModel.pages(AlarmPreset.TWO.alarms(null, 0), null).size)
    }
}
