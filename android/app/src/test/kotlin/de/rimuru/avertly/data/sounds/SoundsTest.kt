package de.rimuru.avertly.data.sounds

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.alarm.AlarmService
import de.rimuru.avertly.data.alarms.AlarmWork
import de.rimuru.avertly.data.health.SelfTest
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.protocol.SelfTestCheck
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** Own sounds on the device: docs/technical/system/sounds.md. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SoundsTest : AppTest() {
    @Inject lateinit var store: SoundStore
    @Inject lateinit var soundWork: SoundWork
    @Inject lateinit var alarmWork: AlarmWork
    @Inject lateinit var selfTest: SelfTestWork

    private val doorbell = context.resources.openRawResource(R.raw.sound_glass).readBytes()

    private fun id(sound: String) = sound.removePrefix("own:")

    private suspend fun TestScope.sync() {
        soundWork.sync()
        settle()
    }

    /** Rings an alarm and returns what it plays. */
    private suspend fun TestScope.ring(sound: String): DataSource {
        val push = ha.alarm(sound = sound)
        receive(push)
        Robolectric.buildService(AlarmService::class.java).create().startCommand(0, 1)
        settle()
        return shadowOf(players.last { shadowOf(it).state == ShadowMediaPlayer.State.STARTED })
            .dataSource
    }

    @Test
    fun `a new sound is loaded as soon as HA says so`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        receive(ha.soundsChanged())
        assertArrayEquals(doorbell, store.file(id(sound))!!.readBytes())
        assertEquals(listOf("Doorbell"), store.sounds.value.map { it.name })
    }

    @Test
    fun `pairing loads own sounds right away`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        val id = installation.local.first().id!!
        installation.requestPairing(id)
        installation.confirmPairing(id, ha.pairingCode!!)
        settle()
        assertTrue(store.loaded(id(sound)))
    }

    @Test
    fun `a loaded sound is not downloaded again`() = test {
        ha.addSound("Doorbell", doorbell)
        sync()
        sync()
        assertEquals(1, ha.soundDownloads.size)
    }

    @Test
    fun `only exactly the announced file is kept`() = test {
        val other = context.resources.openRawResource(R.raw.sound_marimba).readBytes()
        val swapped = ha.addSound("Swapped", other, announced = doorbell.copyOf(other.size))
        val larger = ha.addSound("Larger", doorbell + doorbell, announced = doorbell)
        val noSound = ha.addSound("Page", "<html>".repeat(100).toByteArray())
        sync()
        assertNull(store.file(id(swapped)))
        assertNull(store.file(id(larger)))
        assertNull(store.file(id(noSound)))
    }

    @Test
    fun `a file larger than announced is not read to its end`() = test {
        ha.addSound("Huge", ByteArray(10 * 1024 * 1024), announced = doorbell)
        sync()
        assertTrue(ha.soundBytesRead < 2L * doorbell.size)
    }

    @Test
    fun `an unreachable HA is tried again`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        ha.reachable = false
        sync()
        assertNull(store.file(id(sound)))
        ha.reachable = true
        retryWork()
        assertTrue(store.loaded(id(sound)))
    }

    @Test
    fun `an alarm plays its own sound`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        sync()
        assertEquals(
            DataSource.toDataSource(context, android.net.Uri.fromFile(store.file(id(sound)))),
            ring(sound),
        )
    }

    @Test
    fun `a sound not loaded yet plays the level's, and is loaded for next time`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        val playing = ring(sound)
        assertEquals(
            DataSource.toDataSource(
                context,
                AlarmNotifications.rawSound(context, "sound_falling_tone"),
            ),
            playing,
        )
        assertTrue(store.loaded(id(sound)))
    }

    @Test
    fun `a removed sound stays while an active alarm names it`() = test {
        val sound = ha.addSound("Doorbell", doorbell)
        sync()
        val alarm = ha.alarm(sound = sound)
        receive(alarm)

        ha.sounds.remove(id(sound))
        receive(ha.soundsChanged())
        assertTrue(store.loaded(id(sound)))
        assertEquals(emptyList<String>(), store.sounds.value.map { it.name })

        ha.end(alarm.data.alarmId)
        alarmWork.sync()
        settle()
        sync()
        assertFalse(store.loaded(id(sound)))
    }

    @Test
    fun `the self-test loads missing sounds and reports those it cannot`() = test {
        val loads = ha.addSound("Doorbell", doorbell)
        val broken = ha.addSound("Broken", doorbell, announced = doorbell.copyOf(10))
        selfTest.now()
        settle()
        assertTrue(store.loaded(id(loads)))
        assertNull(store.file(id(broken)))
        val sounds = ha.selfTests.last().checks.single { it.name == SelfTest.SOUNDS }
        assertEquals(SelfTestCheck(SelfTest.SOUNDS, false), sounds)

        ha.sounds.remove(id(broken))
        selfTest.now()
        settle()
        assertTrue(ha.selfTests.last().checks.single { it.name == SelfTest.SOUNDS }.ok)
    }
}
