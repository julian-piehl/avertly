package de.rimuru.avertly.data.keys

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.data.protocol.AlarmStatus.DELIVERED
import de.rimuru.avertly.testing.AppTest
import de.rimuru.avertly.testing.FakeHa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A new key without missing an alarm: docs/technical/protocol.md#keys. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class KeyRotationTest : AppTest() {
    @Test
    fun `the app takes a renewed key and confirms it`() = test {
        receive(ha.renewKey("key2"))

        assertEquals(FakeHa.newKey("key2").kid, ha.currentKey.kid)
        val push = ha.alarm()
        receive(push)
        assertTrue(startedRinging())
    }

    @Test
    fun `the old key keeps working until HA confirmed the switch`() = test {
        val old = ha.currentKey
        ha.confirmationLost = true
        receive(ha.renewKey("key2"))
        // HA keeps encrypting with the old key while it waits for the confirmation
        clock.now += 2 * 60 * 60

        receive(ha.alarm(), push = { ha.push(it, ha.alarm(), with = old) })

        assertTrue(startedRinging())
    }

    @Test
    fun `a second renewal before the confirmation keeps the key HA still uses`() = test {
        val old = ha.currentKey
        ha.confirmationLost = true
        receive(ha.renewKey("key2"))
        receive(ha.renewKey("key3"))
        clock.now += 2 * 60 * 60

        receive(ha.alarm(), push = { ha.push(it, ha.alarm(), with = old) })

        assertTrue(startedRinging())
    }

    @Test
    fun `an alarm with a key the phone missed still rings`() = test {
        // HA switched, but the answer to the confirmation was lost
        ha.currentKey = FakeHa.newKey("key2")
        val push = ha.alarm()

        receive(push)

        assertTrue(startedRinging())
        assertEquals(listOf(push.data.alarmId to DELIVERED), ha.reports)
        receive(ha.alarm())
        assertTrue(startedRinging())
    }
}
