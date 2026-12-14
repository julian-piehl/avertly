package de.rimuru.avertly.data.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How long the answer to HA's silent test waited, by the clock since boot. */
class CheckAgeTest {
    @Test
    fun `whole seconds since the check was received`() {
        assertEquals(12L, checkAge(receivedAt = 5_000, receivedBoot = 3, now = 17_900, boot = 3))
    }

    @Test
    fun `unknown after a restart, which resets the clock`() {
        assertNull(checkAge(receivedAt = 5_000, receivedBoot = 3, now = 90_000, boot = 4))
    }

    @Test
    fun `unknown without a time of receipt`() {
        assertNull(checkAge(receivedAt = -1, receivedBoot = 3, now = 17_900, boot = 3))
    }
}
