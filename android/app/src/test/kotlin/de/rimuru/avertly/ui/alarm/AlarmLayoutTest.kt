package de.rimuru.avertly.ui.alarm

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which layout a window gets: docs/technical/app/alarming.md#alarm-screen. */
class AlarmLayoutTest {
    @Test
    fun `phones and open foldables get the column`() {
        assertEquals(AlarmLayout.COLUMN, alarmLayout(390.dp, 844.dp))
        assertEquals(AlarmLayout.COLUMN, alarmLayout(360.dp, 640.dp))
        assertEquals(AlarmLayout.COLUMN, alarmLayout(673.dp, 841.dp))
    }

    @Test
    fun `tablets get the large layouts`() {
        assertEquals(AlarmLayout.LARGE_COLUMN, alarmLayout(800.dp, 1280.dp))
        assertEquals(AlarmLayout.LARGE_SIDE, alarmLayout(1280.dp, 800.dp))
    }

    @Test
    fun `little height puts the actions beside the alarm`() {
        assertEquals(AlarmLayout.SIDE, alarmLayout(844.dp, 390.dp))
    }

    @Test
    fun `a flip phone's outer screen gets the small layout`() {
        assertEquals(AlarmLayout.SMALL, alarmLayout(340.dp, 340.dp))
    }
}
