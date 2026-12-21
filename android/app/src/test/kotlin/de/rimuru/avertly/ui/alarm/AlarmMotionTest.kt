package de.rimuru.avertly.ui.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The alarm screen's motion: docs/technical/app/alarming.md#alarm-screen. */
class AlarmMotionTest {
    @Test
    fun `moves only while the alarm waits, and never with animations off`() {
        assertTrue(AlarmMotion.runs(acknowledged = false, animationsOff = false))
        assertFalse(AlarmMotion.runs(acknowledged = true, animationsOff = false))
        assertFalse(AlarmMotion.runs(acknowledged = false, animationsOff = true))
    }

    @Test
    fun `the glow breathes between 75 percent and full every 4 seconds`() {
        assertEquals(0.75f, AlarmMotion.breath(0), 0.001f)
        assertEquals(1f, AlarmMotion.breath(2000), 0.001f)
        assertEquals(0.75f, AlarmMotion.breath(4000), 0.001f)
    }

    @Test
    fun `two rings grow from the halo, the second one and a half seconds later`() {
        assertEquals(1f to 0f, AlarmMotion.ring(0, 0))
        assertNull(AlarmMotion.ring(1000, 1))
        assertNotNull(AlarmMotion.ring(1500, 1))
        for (ms in 0L..6000L step 100) {
            val (scale, alpha) = AlarmMotion.ring(ms, 0)!!
            assertTrue(scale in 1f..AlarmMotion.RING_GROWTH)
            assertTrue(alpha in 0f..AlarmMotion.RING_ALPHA)
        }
    }

    @Test
    fun `the thumb nudges once after about a second, then every 6 seconds`() {
        assertEquals(0f, AlarmMotion.nudge(0))
        assertEquals(AlarmMotion.NUDGE_DP, AlarmMotion.nudge(1080), 0.01f)
        assertEquals(0f, AlarmMotion.nudge(2400))
        assertEquals(AlarmMotion.nudge(1000), AlarmMotion.nudge(7000))
    }
}
