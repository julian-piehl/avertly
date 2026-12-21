package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmPolicyTest {
    private fun entry(
        id: String,
        level: Level,
        receivedAt: Long,
        acknowledged: Boolean = false,
        autoEndAfter: Int? = null,
    ) =
        AlarmEntry(
            AlarmContent(id, "type", level, id, null, receivedAt, autoEndAfter),
            receivedAt = receivedAt,
            acknowledgedAt = if (acknowledged) receivedAt else null,
        )

    @Test
    fun `higher levels and newer alarms come first, acknowledged ones leave the screen`() {
        val alert = entry("alert", Level.ALERT, 30)
        val oldFire = entry("old fire", Level.EMERGENCY, 10)
        val newFire = entry("new fire", Level.EMERGENCY, 20)
        val done = entry("done", Level.EMERGENCY, 40, acknowledged = true)
        assertEquals(
            listOf("new fire", "old fire", "alert"),
            AlarmPolicy.shown(listOf(alert, oldFire, newFire, done)).map { it.alarmId },
        )
    }

    @Test
    fun `notifications sort like the alarm screen, acknowledged ones last`() {
        val alert = entry("alert", Level.ALERT, 30)
        val oldFire = entry("old fire", Level.EMERGENCY, 10)
        val newFire = entry("new fire", Level.EMERGENCY, 1_000_000_000)
        val done = entry("done", Level.EMERGENCY, 40, acknowledged = true)
        assertEquals(
            listOf("new fire", "old fire", "alert", "done"),
            listOf(done, alert, oldFire, newFire).sortedBy(AlarmPolicy::sortKey).map { it.alarmId },
        )
    }

    @Test
    fun `rings until the maximum ring time, then the next alarm with time left`() {
        val fire = entry("fire", Level.EMERGENCY, 0)
        val door = entry("door", Level.ALERT, 290)
        val entries = listOf(fire, door)
        assertEquals("fire", AlarmPolicy.ringing(entries, 299)?.alarmId)
        // The emergency's 5 minutes are over; the doorbell still has its minute
        assertEquals("door", AlarmPolicy.ringing(entries, 300)?.alarmId)
        assertNull(AlarmPolicy.ringing(entries, 350))
        assertEquals(300L, AlarmPolicy.nextChange(entries, 0))
    }

    @Test
    fun `acknowledged alarms never ring, info never rings`() {
        assertNull(AlarmPolicy.ringing(listOf(entry("a", Level.EMERGENCY, 0, true)), 1))
        assertNull(AlarmPolicy.ringing(listOf(entry("i", Level.INFO, 0)), 0))
    }

    @Test
    fun `a silenced alarm stays shown but no longer rings`() {
        val silenced = entry("a", Level.EMERGENCY, 0).copy(silenced = true)
        assertEquals(listOf(silenced), AlarmPolicy.shown(listOf(silenced)))
        assertNull(AlarmPolicy.ringing(listOf(silenced), 1))
    }

    @Test
    fun `auto end follows the alarm's start, not the receipt`() {
        val late = entry("late", Level.ALERT, 100, autoEndAfter = 60).copy(delaySeconds = 30)
        assertEquals(130L, late.autoEndsAt)
        assertEquals(emptyList<AlarmEntry>(), AlarmPolicy.autoEnded(listOf(late), 129))
        assertEquals(listOf(late), AlarmPolicy.autoEnded(listOf(late), 130))
    }

    @Test
    fun `time in a call does not count toward the ring time`() {
        val fire = entry("fire", Level.EMERGENCY, 0)
        val end = fire.ringsUntil

        val inCall = fire.inCall(true, now = 10)
        assertEquals(true, inCall.rings(end + 600))
        assertNull(AlarmPolicy.nextChange(listOf(inCall), end + 600))

        val after = inCall.inCall(false, now = 610)
        assertEquals(end + 600, after.ringsUntil)
        assertEquals(true, after.rings(end + 599))
        assertEquals(false, after.rings(end + 600))
    }

    @Test
    fun `a call after the ring time ran out does not bring it back`() {
        val fire = entry("fire", Level.EMERGENCY, 0)

        val inCall = fire.inCall(true, now = fire.ringsUntil + 1)

        assertEquals(fire, inCall)
        assertEquals(false, inCall.rings(fire.ringsUntil + 2))
    }
}
