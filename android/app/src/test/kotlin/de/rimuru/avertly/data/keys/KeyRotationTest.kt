package de.rimuru.avertly.data.keys

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.data.protocol.AlarmStatus.DELIVERED
import de.rimuru.avertly.testing.AppTest
import de.rimuru.avertly.testing.FakeHa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A new key without missing an alarm: docs/technical/system/protocol.md#keys. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class KeyRotationTest : AppTest() {
    @Test
    fun `the app takes a renewed key and confirms it`() = test {
        receive(ha.renewKey())

        assertEquals(FakeHa.keyNamed("key2").kid, ha.currentKey.kid)
        val push = ha.alarm()
        receive(push)
        assertTrue(startedRinging())
    }

    @Test
    fun `the old key keeps working until HA confirmed the switch`() = test {
        val old = ha.currentKey
        ha.confirmationLost = true
        receive(ha.renewKey())
        // HA keeps encrypting with the old key while it waits for the confirmation
        clock.now += 2 * 60 * 60

        receive(ha.alarm(), push = { ha.push(it, ha.alarm(), with = old) })

        assertTrue(startedRinging())
    }

    @Test
    fun `a second renewal before the confirmation keeps the key HA still uses`() = test {
        val old = ha.currentKey
        ha.confirmationLost = true
        receive(ha.renewKey())
        receive(ha.renewKey())
        clock.now += 2 * 60 * 60

        receive(ha.alarm(), push = { ha.push(it, ha.alarm(), with = old) })

        assertTrue(startedRinging())
    }

    @Test
    fun `an alarm with a key the device does not hold still rings and the device takes a new key`() =
        test {
            // e.g. someone took a key with this device's login, or the device lost its own
            ha.currentKey = FakeHa.keyNamed("other")
            val push = ha.alarm()

            receive(push)

            assertTrue(startedRinging())
            assertEquals(listOf(push.data.alarmId to DELIVERED), ha.reports)
            assertEquals(FakeHa.keyNamed("key2").kid, ha.currentKey.kid)
            receive(ha.alarm())
            assertTrue(startedRinging())
        }

    @Test
    fun `a confirmation whose answer got lost is settled by the retry without a new key`() = test {
        val old = ha.currentKey
        ha.confirmationAnswerLost = true
        receive(ha.renewKey())
        ha.confirmationAnswerLost = false
        val handouts = ha.keyHandouts
        // The failed check's retry settles it
        retryWork()
        clock.now += 2 * 60 * 60

        receive(ha.alarm(), push = { ha.push(it, ha.alarm(), with = old) })

        assertEquals(handouts, ha.keyHandouts)
        assertFalse(startedRinging())
    }

    @Test
    fun `envelopes with made-up keys cost one key check and no alarm sync`() = test {
        val keyChecks = ha.keyRequests
        val syncs = ha.activeAlarmRequests
        repeat(5) {
            context.sendBroadcast(ha.push(context, ha.alarm(), with = FakeHa.keyNamed("stray$it")))
        }
        settle()

        assertEquals(keyChecks + 1, ha.keyRequests)
        assertEquals(1, ha.keyHandouts)
        assertEquals(syncs, ha.activeAlarmRequests)
        assertFalse(startedRinging())
    }

    @Test
    fun `made-up keys arriving one after another cost one key check per quarter hour`() = test {
        val keyChecks = ha.keyRequests
        suspend fun stray(n: Int) =
            receive(
                ha.alarm(),
                push = { ha.push(it, ha.alarm(), with = FakeHa.keyNamed("stray$n")) },
            )

        stray(1)
        passTime(60)
        stray(2)
        assertEquals(keyChecks + 1, ha.keyRequests)

        passTime(15 * 60)
        stray(3)
        assertEquals(keyChecks + 2, ha.keyRequests)
    }
}
