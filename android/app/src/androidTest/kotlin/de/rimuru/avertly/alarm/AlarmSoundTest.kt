package de.rimuru.avertly.alarm

import android.media.AudioAttributes
import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.testing.DeviceTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What Robolectric only simulates: docs/technical/app/alarming.md#ringing. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AlarmSoundTest : DeviceTest() {
    private val audio
        get() = context.getSystemService(AudioManager::class.java)

    private var mediaVolume = 0
    private var alarmVolume = 0

    @Before
    fun quietDevice() {
        mediaVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        alarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)
        // Do Not Disturb as people turn it on; it lets alarms through, Total silence would not
        shell("cmd notification set_dnd priority")
    }

    @After
    fun restoreSound() {
        shell("cmd notification set_dnd off")
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, mediaVolume, 0)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, alarmVolume, 0)
    }

    @Test
    fun anEmergencyRingsOnTheAlarmStreamAtFullVolumeThroughDoNotDisturbAndMutedMedia() {
        receive(ha.alarm())

        waitFor("the alarm sound") {
            audio.activePlaybackConfigurations.any {
                it.audioAttributes.usage == AudioAttributes.USAGE_ALARM
            }
        }
        assertFalse("alarm stream muted", audio.isStreamMute(AudioManager.STREAM_ALARM))
        assertEquals(
            audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            audio.getStreamVolume(AudioManager.STREAM_ALARM),
        )
    }
}
