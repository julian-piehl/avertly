package de.rimuru.avertly.alarm

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmPolicy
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
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** Sound, vibration and the full-screen alarm: docs/technical/android-app.md#alarms. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AlarmServiceTest : AppTest() {
    @Inject lateinit var controller: AlarmController

    private val audio
        get() = context.getSystemService(AudioManager::class.java)

    private val vibrating
        get() = shadowOf(context.getSystemService(android.os.Vibrator::class.java)).isVibrating

    /** Receives an alarm and starts the service, as Android does on the app's request. */
    private suspend fun TestScope.ring(
        level: Level = Level.EMERGENCY
    ): Pair<String, ServiceController<AlarmService>> {
        val push = ha.alarm(level = level)
        receive(push)
        val service = Robolectric.buildService(AlarmService::class.java).create().startCommand(0, 1)
        settle()
        return push.data.alarmId to service
    }

    private val ServiceController<AlarmService>.shadow
        get() = shadowOf(get())

    private fun ServiceController<AlarmService>.stopped() =
        shadow.isStoppedBySelf.also { if (it) destroy() }

    private val playing
        get() =
            players.lastOrNull()?.let { shadowOf(it).state == ShadowMediaPlayer.State.STARTED } ==
                true

    private val usage
        get() = shadowOf(players.last()).audioAttributes.usage

    @Test
    fun `an emergency rings full screen on the alarm stream at full volume`() = test {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val (_, service) = ring()

        val shown = service.shadow.lastForegroundNotification
        assertEquals(AlarmNotifications.CHANNEL_ALARM, shown.channelId)
        assertNotNull(shown.fullScreenIntent)
        assertTrue(playing)
        assertEquals(AudioAttributes.USAGE_ALARM, usage)
        assertEquals(
            audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            audio.getStreamVolume(AudioManager.STREAM_ALARM),
        )
        assertTrue(vibrating)
    }

    @Test
    fun `acknowledging stops the ringing and restores the alarm volume`() = test {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val (alarmId, service) = ring()

        controller.acknowledge(alarmId)
        settle()

        assertTrue(service.stopped())
        assertFalse(playing)
        assertFalse(vibrating)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun `ringing ends after the maximum ring time, the alarm stays`() = test {
        val (alarmId, service) = ring()

        passTime(AlarmPolicy.EMERGENCY_RING_SECONDS)

        assertTrue(service.stopped())
        assertEquals(AlarmNotifications.CHANNEL_ACTIVE, notification(alarmId)!!.channelId)
    }

    @Test
    fun `an alert plays on the ring stream`() = test {
        val (_, service) = ring(Level.ALERT)

        assertEquals(
            AlarmNotifications.CHANNEL_ALERT,
            service.shadow.lastForegroundNotification.channelId,
        )
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_RINGTONE, usage)
        assertTrue(vibrating)
    }

    @Test
    fun `an alert only vibrates in vibrate mode`() = test {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        ring(Level.ALERT)

        assertEquals(emptyList<Any>(), players)
        assertTrue(vibrating)
    }

    @Test
    fun `an alert stays silent in Do Not Disturb but shows full screen`() = test {
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val (_, service) = ring(Level.ALERT)

        assertEquals(emptyList<Any>(), players)
        assertFalse(vibrating)
        assertNotNull(service.shadow.lastForegroundNotification.fullScreenIntent)
    }

    @Test
    fun `a sound that cannot be played falls back and never stops the alarm`() = test {
        val broken = Uri.parse("content://media/deleted/1")
        Settings.System.putString(
            context.contentResolver,
            Settings.System.ALARM_ALERT,
            broken.toString(),
        )
        ShadowMediaPlayer.addException(
            DataSource.toDataSource(context, broken),
            java.io.IOException("gone"),
        )
        ShadowMediaPlayer.addException(
            DataSource.toDataSource(context, Settings.System.DEFAULT_ALARM_ALERT_URI),
            java.io.IOException("gone"),
        )

        val (_, service) = ring()

        assertFalse(service.stopped())
        assertTrue(vibrating)
        assertNotNull(service.shadow.lastForegroundNotification.fullScreenIntent)
    }

    @Test
    fun `refused as foreground service, the alarm rings as a notification`() = test {
        val push = ha.alarm()
        receive(push)
        val service = Robolectric.buildService(AlarmService::class.java).create()
        shadowOf(service.get()).setThrowInStartForeground(IllegalStateException("not allowed"))
        service.startCommand(0, 1)
        settle()

        val fallback = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_FALLBACK, fallback.channelId)
        assertNotNull(fallback.fullScreenIntent)
        assertTrue(fallback.flags and Notification.FLAG_INSISTENT != 0)
    }

    @Test
    fun `once the service rings, the fallback stops ringing`() = test {
        val push = ha.alarm()
        receive(push)
        val refused = Robolectric.buildService(AlarmService::class.java).create()
        shadowOf(refused.get()).setThrowInStartForeground(IllegalStateException("not allowed"))
        refused.startCommand(0, 1)
        settle()

        Robolectric.buildService(AlarmService::class.java).create().startCommand(0, 1)
        settle()

        // Its notification would ring on its own channel next to the service's sound
        assertNull(notification(push.data.alarmId))
        assertEquals(1, players.count { shadowOf(it).state == ShadowMediaPlayer.State.STARTED })
    }

    @Test
    fun `a new alarm or a new start never plays a second sound`() = test {
        val (_, service) = ring(Level.ALERT)

        service.startCommand(0, 2)
        // A higher level takes over the sound
        receive(ha.alarm(level = Level.EMERGENCY))
        settle()

        assertEquals(1, players.count { shadowOf(it).state == ShadowMediaPlayer.State.STARTED })
    }

    @Test
    fun `vibration goes on after the power button turned the screen off`() = test {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        ring(Level.ALERT)

        // What Android does to every app's vibration on a power button press
        context.getSystemService(android.os.Vibrator::class.java).cancel()
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        settle()

        assertTrue(vibrating)
    }

    @Test
    fun `an acknowledged alarm does not start vibrating again on screen off`() = test {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        val (alarmId, _) = ring(Level.ALERT)
        controller.acknowledge(alarmId)
        settle()

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        settle()

        assertFalse(vibrating)
    }

    @Test
    fun `turning the screen off brings up the full-screen alarm`() = test {
        val (alarmId, _) = ring()

        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        settle()

        assertNotNull(notification(alarmId)!!.fullScreenIntent)
    }
}
