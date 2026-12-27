package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.EndReason
import de.rimuru.avertly.data.protocol.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPolicyTest {
    private val day = 24 * 3600L
    private val now = 30 * day

    private fun local(id: String, started: Long) =
        HistoryEntry(
            AlarmContent(id, "type", Level.EMERGENCY, id, null, started),
            receivedAt = started,
            acknowledgedAt = started + 5,
            endedAt = started + 60,
        )

    private fun fromHa(id: String, started: Long, ended: Long? = started + 60) =
        Alarm(
            id,
            "type",
            Level.EMERGENCY,
            id,
            started = started,
            ended = ended,
            canEnd = true,
            acknowledged = false,
            acknowledgedBy = listOf("Anna"),
            acknowledgedOn = emptyList(),
            acknowledgedElsewhere = false,
            endReason = EndReason.APP,
            endedBy = "Anna",
        )

    @Test
    fun `kept for 7 days after the end, newest first`() {
        val old = local("old", now - 8 * day)
        val recent = local("recent", now - day)
        val newer = local("newer", now - 60)
        assertEquals(
            listOf("newer", "recent"),
            HistoryPolicy.kept(listOf(old, recent, newer), now).map { it.alarmId },
        )
    }

    @Test
    fun `HA completes known alarms and adds missed ones, active ones stay out`() {
        val known = local("known", now - day)
        val merged =
            HistoryPolicy.merge(
                listOf(known),
                listOf(
                    fromHa("known", now - day),
                    fromHa("missed", now - 2 * day),
                    fromHa("active", now - 10, ended = null),
                ),
                now,
            )
        assertEquals(listOf("known", "missed"), merged.map { it.alarmId })
        // The device's own times stay; how it ended comes from HA
        assertEquals(known.acknowledgedAt, merged[0].acknowledgedAt)
        assertEquals("Anna", merged[0].endedBy)
        assertEquals(null, merged[1].receivedAt)
    }

    @Test
    fun `acknowledged as only HA knows it has no made-up time`() {
        val missed = HistoryEntry.of(fromHa("missed", now - day).copy(acknowledged = true))

        assertTrue(missed.acknowledged)
        assertNull(missed.acknowledgedAt)
    }

    @Test
    fun `test alarms of the app kept by earlier versions are dropped`() {
        val test = local("test", now - 60).copy(local = true)
        val real = local("real", now - 120)
        assertEquals(listOf("real"), HistoryPolicy.kept(listOf(test, real), now).map { it.alarmId })
    }
}
