package de.rimuru.avertly.alarm

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmHistory
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.testing.AppTest
import de.rimuru.avertly.ui.setup.ringTest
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
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowToneGenerator
import org.robolectric.shadows.util.DataSource

/** Sound, vibration and the full-screen alarm: docs/technical/app/alarming.md#ringing. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AlarmServiceTest : AppTest() {
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var alarms: ActiveAlarms
    @Inject lateinit var history: AlarmHistory

    private val audio
        get() = context.getSystemService(AudioManager::class.java)

    private val vibrating
        get() = shadowOf(context.getSystemService(android.os.Vibrator::class.java)).isVibrating

    /** Receives an alarm and starts the service, as Android does on the app's request. */
    private suspend fun TestScope.ring(
        level: Level = Level.EMERGENCY,
        sound: String? = null,
        ringFor: Int? = null,
    ): Pair<String, ServiceController<AlarmService>> {
        val push = ha.alarm(level = level, sound = sound, ringFor = ringFor)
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
        get() = started != null

    private val usage
        get() = shadowOf(started!!).audioAttributes.usage

    /** What the playing sound is. */
    private val source
        get() = shadowOf(started!!).dataSource

    private fun raw(name: String) =
        DataSource.toDataSource(context, AlarmNotifications.rawSound(context, name))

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
    fun `started after the alarm ended, the service stops and leaves no notification`() = test {
        val push = ha.alarm()
        receive(push)
        startedRinging()
        controller.ended(push.data.alarmId)
        settle()

        val service = Robolectric.buildService(AlarmService::class.java).create().startCommand(0, 1)
        settle()

        assertTrue(service.shadow.isForegroundStopped)
        assertTrue(service.shadow.notificationShouldRemoved)
        assertTrue(service.stopped())
    }

    @Test
    fun `the local test takes the emergency path with a calm sound`() = test {
        ringTest(controller, clock, "Test", "Text")
        settle()
        Robolectric.buildService(AlarmService::class.java).create().startCommand(0, 1)
        settle()

        assertEquals(AudioAttributes.USAGE_ALARM, usage)
        assertEquals(raw("sound_glass"), source)
    }

    @Test
    fun `the local test ends on acknowledgement and stays out of the history`() = test {
        ringTest(controller, clock, "Test", "Text")
        settle()
        val testId = alarms.entries.value.single().alarmId

        controller.acknowledge(testId)
        settle()

        assertTrue(alarms.entries.value.isEmpty())
        assertTrue(history.entries.value.isEmpty())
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
    fun `the alarm volume is restored at the next start after the process died while ringing`() =
        test {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
            ring()
            // The process dies; meanwhile the alarm ends, so nothing rings at the next start
            alarms.update { emptyList() }

            controller.restore()

            assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        }

    @Test
    fun `without a chosen ring time an emergency rings its default, the alarm stays`() = test {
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
    fun `an emergency rings with the falling tone`() = test {
        ring(Level.EMERGENCY)
        assertEquals(raw("sound_falling_tone"), source)
    }

    @Test
    fun `an alert rings with glass`() = test {
        ring(Level.ALERT)
        assertEquals(raw("sound_glass"), source)
    }

    @Test
    fun `an alarm plays the sound it chose`() = test {
        val ringtone = Uri.parse("content://media/ringtone/7")
        Settings.System.putString(
            context.contentResolver,
            Settings.System.RINGTONE,
            ringtone.toString(),
        )
        ring(Level.ALERT, sound = "device_ringtone")
        assertEquals(DataSource.toDataSource(context, ringtone), source)
    }

    @Test
    fun `an unknown sound plays the level's`() = test {
        ring(sound = "gong")
        assertEquals(raw("sound_falling_tone"), source)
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

        val (_, service) = ring(sound = "device_alarm")

        assertEquals(raw("sound_falling_tone"), source)
        assertFalse(service.stopped())
        assertTrue(vibrating)
        assertNotNull(service.shadow.lastForegroundNotification.fullScreenIntent)
    }

    @Test
    fun `a sound that fails while playing gives way to the next, never in a loop`() = test {
        ring(sound = "glass")

        shadowOf(started!!).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        settle()
        assertEquals(raw("sound_falling_tone"), source)

        // The level's sound fails too; with no other left, the alarm stays without sound
        shadowOf(started!!).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        settle()
        assertFalse(playing)
        assertTrue(vibrating)
    }

    @Test
    fun `a looping sound has its next pass ready, so passes follow without a gap`() = test {
        ring()
        val (first, second) = players
        assertEquals(ShadowMediaPlayer.State.PREPARED, shadowOf(second).state)

        // The sound is 60 seconds long here; Android starts the next pass as this one ends
        passTime(59)
        second.start()
        passTime(1)

        assertEquals(ShadowMediaPlayer.State.END, shadowOf(first).state)
        assertEquals(second, started)
        assertEquals(ShadowMediaPlayer.State.PREPARED, shadowOf(players[2]).state)
        assertEquals(shadowOf(second).dataSource, shadowOf(players[2]).dataSource)
    }

    @Test
    fun `an alarm rings as long as it chose`() = test {
        val (alarmId, service) = ring(ringFor = 10)

        passTime(9)
        assertTrue(playing)
        passTime(1)

        assertTrue(service.stopped())
        assertEquals(AlarmNotifications.CHANNEL_ACTIVE, notification(alarmId)!!.channelId)
    }

    @Test
    fun `an alert rings as long as it chose, beyond the emergency default`() = test {
        val (_, service) = ring(Level.ALERT, ringFor = 10 * 60)

        passTime(10 * 60 - 1)
        assertFalse(service.stopped())
        passTime(1)

        assertTrue(service.stopped())
    }

    @Test
    fun `an alarm never rings beyond 30 minutes`() = test {
        val (_, service) = ring(ringFor = 2 * 60 * 60)

        passTime(AlarmPolicy.MAX_RING_SECONDS - 1)
        assertFalse(service.stopped())
        passTime(1)

        assertTrue(service.stopped())
    }

    @Test
    fun `ringing once plays the sound through, then the alarm stays silent`() = test {
        val (alarmId, service) = ring(ringFor = 0)
        // No next pass prepared
        assertEquals(1, players.size)

        // The sound is 60 seconds long here; the emergency could ring for 5 minutes
        passTime(61)

        assertTrue(service.stopped())
        assertFalse(vibrating)
        assertEquals(AlarmNotifications.CHANNEL_ACTIVE, notification(alarmId)!!.channelId)
    }

    @Test
    fun `ringing once on vibrate vibrates once`() = test {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        val (_, service) = ring(Level.ALERT, ringFor = 0)
        assertTrue(vibrating)

        passTime(2)

        assertTrue(service.stopped())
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

    private fun connect(vararg types: Int) = types.forEach {
        shadowOf(audio)
            .addOutputDevice(AudioDeviceInfoBuilder.newBuilder().setType(it).build(), true)
    }

    @Test
    fun `in a call an emergency stays off the speaker, with a quiet tone in the call`() = test {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        audio.mode = AudioManager.MODE_IN_CALL

        ring()

        assertFalse(playing)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        assertTrue(vibrating)
        assertTrue(ShadowToneGenerator.getPlayedTones().isNotEmpty())
    }

    @Test
    fun `a call starting while it rings turns it discreet, the end loud again`() = test {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        ring()

        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        settle()
        assertFalse(playing)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))

        audio.mode = AudioManager.MODE_NORMAL
        settle()
        assertTrue(playing)
    }

    @Test
    fun `time in a call does not count toward the ring time`() = test {
        audio.mode = AudioManager.MODE_IN_CALL
        val (_, service) = ring()

        passTime(AlarmPolicy.EMERGENCY_RING_SECONDS + 60)
        assertFalse(service.stopped())

        audio.mode = AudioManager.MODE_NORMAL
        settle()
        assertTrue(playing)
        // Ringing again for its whole ring time
        passTime(AlarmPolicy.EMERGENCY_RING_SECONDS - 1)
        assertFalse(service.stopped())
        passTime(1)
        assertTrue(service.stopped())
    }

    @Test
    fun `with headphones the alarm plays on the speaker at full volume and pauses music`() = test {
        connect(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)

        val (alarmId, _) = ring()

        assertTrue(playing)
        assertEquals(
            audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            audio.getStreamVolume(AudioManager.STREAM_ALARM),
        )
        assertEquals(
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            shadowOf(audio).lastAudioFocusRequest.durationHint,
        )

        controller.acknowledge(alarmId)
        settle()
        assertNotNull(shadowOf(audio).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun `with headphones and no speaker to route to, the alarm volume stays`() = test {
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        connect(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)

        ring()

        assertTrue(playing)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }
}
