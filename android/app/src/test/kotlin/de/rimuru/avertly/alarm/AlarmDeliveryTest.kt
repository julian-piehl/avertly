package de.rimuru.avertly.alarm

import android.app.Notification
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.AlarmWork
import de.rimuru.avertly.data.protocol.AcknowledgedData
import de.rimuru.avertly.data.protocol.AlarmStatus.ACKNOWLEDGED
import de.rimuru.avertly.data.protocol.AlarmStatus.DELIVERED
import de.rimuru.avertly.data.protocol.EndedData
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.protocol.PushMessage
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** From HA's push to HA hearing back: docs/technical/app/alarming.md#reports-to-home-assistant. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AlarmDeliveryTest : AppTest() {
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var work: AlarmWork

    private fun ended(alarmId: String) =
        PushMessage.Ended(ha.id("message"), clock.now, EndedData(alarmId))

    private fun Notification.action(text: Int) =
        actions.orEmpty().find { it.title == context.getString(text) }

    @Test
    fun `an emergency rings and is reported delivered`() = test {
        val push = ha.alarm()
        receive(push)

        assertTrue(startedRinging())
        assertEquals(listOf(push.data.alarmId to DELIVERED), ha.reports)
    }

    @Test
    fun `an info alarm only notifies`() = test {
        val push = ha.alarm("Washing machine done", Level.INFO)
        receive(push)

        assertFalse(startedRinging())
        val shown = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_INFO, shown.channelId)
        assertEquals(marked("Washing machine done"), shown.title)
        assertEquals(listOf(push.data.alarmId to DELIVERED), ha.reports)
    }

    @Test
    fun `an info alarm still active is not shown again by a sync`() = test {
        val push = ha.alarm("Washing machine done", Level.INFO)
        receive(push)
        notifications.cancel(push.data.alarmId)
        clock.now += 2 * 24 * 60 * 60

        work.sync()
        settle()

        assertNull(notification(push.data.alarmId))
    }

    @Test
    fun `an info alarm missed while unreachable is shown once`() = test {
        // The push never arrived
        val missed = ha.alarm("Washing machine done", Level.INFO)
        work.sync()
        settle()
        assertNotNull(notification(missed.data.alarmId))
        notifications.cancel(missed.data.alarmId)

        work.sync()
        settle()

        assertNull(notification(missed.data.alarmId))
    }

    @Test
    fun `acknowledging from the notification is reported and silences the alarm`() = test {
        receive(ha.alarm("Fire"))
        val push = ha.alarm("Water")
        receive(push)
        // The first alarm keeps ringing in the service's notification; this one has its own
        val waiting = notification(push.data.alarmId)!!

        waiting.action(R.string.alarm_acknowledge)!!.actionIntent.send()
        settle()

        assertTrue(push.data.alarmId to ACKNOWLEDGED in ha.reports)
        val silent = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_ACTIVE, silent.channelId)
        assertNull(silent.action(R.string.alarm_acknowledge))
    }

    @Test
    fun `acknowledging one alarm silences the others, which still wait to be acknowledged`() =
        test {
            val fire = ha.alarm("Fire")
            receive(fire)
            val water = ha.alarm("Water")
            receive(water)

            controller.acknowledge(water.data.alarmId)
            settle()

            assertEquals(
                AlarmNotifications.CHANNEL_ACTIVE,
                notification(fire.data.alarmId)!!.channelId,
            )
            assertNotNull(notification(fire.data.alarmId)!!.action(R.string.alarm_acknowledge))
            assertFalse(fire.data.alarmId to ACKNOWLEDGED in ha.reports)

            // A new alarm rings again
            startedRinging()
            receive(ha.alarm("Smoke"))
            assertTrue(startedRinging())
        }

    /** The user swipes the notification away: Android removes it and tells the app. */
    private suspend fun TestScope.swipe(alarmId: String) {
        val shown = notification(alarmId)!!
        notifications.cancel(alarmId)
        shown.deleteIntent.send()
        settle()
    }

    @Test
    fun `an alarm swiped away before acknowledging comes back`() = test {
        receive(ha.alarm("Fire"))
        val push = ha.alarm("Water")
        receive(push)

        swipe(push.data.alarmId)

        assertNotNull(notification(push.data.alarmId))
    }

    @Test
    fun `an acknowledged alarm may be swiped away`() = test {
        receive(ha.alarm("Fire"))
        val push = ha.alarm("Water")
        receive(push)
        controller.acknowledge(push.data.alarmId)
        settle()

        swipe(push.data.alarmId)
        receive(ha.alarm("Smoke"))

        assertNull(notification(push.data.alarmId))
    }

    @Test
    fun `reports wait for a connection and arrive in order`() = test {
        ha.reachable = false
        val push = ha.alarm()
        receive(push)
        controller.acknowledge(push.data.alarmId)
        settle()
        assertEquals(emptyList<Any>(), ha.reports)

        ha.reachable = true
        retryWork()

        assertEquals(
            listOf(push.data.alarmId to DELIVERED, push.data.alarmId to ACKNOWLEDGED),
            ha.reports,
        )
    }

    @Test
    fun `waiting reports go out at once when HA may be reachable again`() = test {
        ha.reachable = false
        val push = ha.alarm()
        receive(push)
        ha.reachable = true

        work.retryWaiting()
        settle()

        assertEquals(listOf(push.data.alarmId to DELIVERED), ha.reports)
    }

    @Test
    fun `a report that gets through takes the waiting ones along`() = test {
        ha.reachable = false
        val first = ha.alarm("Fire")
        receive(first)
        ha.reachable = true

        val second = ha.alarm("Water")
        receive(second)

        assertEquals(
            setOf(first.data.alarmId to DELIVERED, second.data.alarmId to DELIVERED),
            ha.reports.toSet(),
        )
    }

    @Test
    fun `an alarm ended in HA leaves a note how it ended`() = test {
        val push = ha.alarm("Fire")
        receive(push)
        ha.end(push.data.alarmId)

        receive(ended(push.data.alarmId))

        val note = notification(push.data.alarmId)!!
        assertEquals(marked(context.getString(R.string.alarm_ended, "Fire")), note.title)
        assertEquals(context.getString(R.string.alarm_ended_in_ha), note.text)
    }

    @Test
    fun `acknowledged on the user's other device, this one stops without reporting it`() = test {
        val push = ha.alarm()
        receive(push)

        receive(
            PushMessage.Acknowledged(
                ha.id("message"),
                clock.now,
                AcknowledgedData(push.data.alarmId, "Pixel Tablet"),
            )
        )

        assertFalse(push.data.alarmId to ACKNOWLEDGED in ha.reports)
        val shown = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_ACTIVE, shown.channelId)
        assertTrue("Pixel Tablet" in shown.text!!)
    }

    @Test
    fun `a late alarm brings the others in line with HA`() = test {
        val earlier = ha.alarm("Fire")
        receive(earlier)
        // Its Ended message got lost
        ha.end(earlier.data.alarmId)

        receive(ha.alarm("Water", late = 60))

        assertEquals(
            marked(context.getString(R.string.alarm_ended, "Fire")),
            notification(earlier.data.alarmId)!!.title,
        )
    }

    @Test
    fun `alarms missed while unreachable ring with the next sync`() = test {
        // The push never arrived
        val missed = ha.alarm("Fire")

        work.sync()
        settle()

        assertTrue(startedRinging())
        assertEquals(listOf(missed.data.alarmId to DELIVERED), ha.reports)
    }

    @Test
    fun `ending for everyone asks HA and leaves no note`() = test {
        val push = ha.alarm(canEnd = true)
        receive(push)

        controller.endForEveryone(push.data.alarmId)
        settle()

        assertEquals(listOf(push.data.alarmId), ha.endRequests)
        assertNull(notification(push.data.alarmId))
    }

    @Test
    fun `an alarm type that forbids ending cannot be ended from the app`() = test {
        receive(ha.alarm("Fire"))
        val push = ha.alarm("Water", canEnd = false)
        receive(push)
        assertNull(notification(push.data.alarmId)!!.action(R.string.alarm_end))

        controller.endForEveryone(push.data.alarmId)
        settle()

        assertEquals(emptyList<String>(), ha.endRequests)
        assertNotNull(notification(push.data.alarmId))
    }
}
