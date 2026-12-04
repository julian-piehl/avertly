package de.rimuru.avertly.alarm

import de.rimuru.avertly.R
import de.rimuru.avertly.domain.push.PushHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DelayHintTest {
    @Test
    fun `on time below the threshold, then seconds, then minutes`() {
        assertNull(delayHint(PushHandler.DELAYED_AFTER - 1))
        assertEquals(R.string.alarm_delayed_seconds to 45L, delayHint(45))
        assertEquals(R.string.alarm_delayed to 6L, delayHint(6 * 60 + 59))
    }
}
