package de.rimuru.avertly.ui.alarm

import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmPagesTest {
    private fun entry(id: String, acknowledged: Boolean = false) =
        AlarmEntry(
            AlarmContent(id, "type", Level.ALERT, id, null, 0),
            0,
            acknowledgedAt = if (acknowledged) 1 else null,
        )

    @Test
    fun `an acknowledged alarm only shows when opened from its notification`() {
        val entries = listOf(entry("open"), entry("done", acknowledged = true))
        assertEquals(listOf("open"), AlarmViewModel.pages(entries, null).map { it.alarmId })
        assertEquals(
            listOf("open", "done"),
            AlarmViewModel.pages(entries, "done").map { it.alarmId },
        )
    }
}
