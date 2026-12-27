package de.rimuru.avertly.ui.sounds

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.data.sounds.SoundUris
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.testing.AppTest
import java.time.Duration
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.util.DataSource

/** Listening to the sounds alarms can play: docs/technical/system/sounds.md#the-sounds-page. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SoundsPageTest : AppTest() {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Inject lateinit var store: SoundStore
    @Inject lateinit var uris: SoundUris
    @Inject lateinit var soundWork: SoundWork

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val playing
        get() = started != null

    private suspend fun TestScope.open() {
        val viewModel = SoundsViewModel(context, store, uris, soundWork)
        compose.setContent { SoundsPage(viewModel) {} }
        settle()
        compose.waitForIdle()
    }

    /** A progress indicator at [value], give or take the frames the test clock moved on. */
    private fun progressNear(value: Float) =
        SemanticsMatcher("progress near $value") { node ->
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let {
                abs(it.current - value) < 0.01f
            } == true
        }

    /**
     * Starts [name]. The ring around the button then redraws every frame, so Compose is never idle:
     * from here the test moves its clock itself.
     */
    private fun play(name: String) {
        compose.onNodeWithContentDescription(text(R.string.sounds_play, name)).performClick()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeByFrame()
    }

    @Test
    fun `a sound plays until stopped`() = test {
        open()
        val glass = text(R.string.sound_glass)
        play(glass)
        assertEquals(
            DataSource.toDataSource(context, AlarmNotifications.rawSound(context, "sound_glass")),
            shadowOf(started!!).dataSource,
        )
        compose.onNodeWithContentDescription(text(R.string.sounds_stop, glass)).performClick()
        assertFalse(playing)
    }

    @Test
    fun `a sound loops, as an alarm rings, and shows how far each pass is`() = test {
        open()
        val glass = text(R.string.sound_glass)
        play(glass)
        // Every sound lasts 60 seconds in these tests
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))
        // One frame reads the position, the next draws it
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onNode(progressNear(0.25f)).assertExists()
        compose.onNodeWithContentDescription(text(R.string.sounds_stop, glass)).assertExists()
    }

    @Test
    fun `the ring counts every pass in full, also after a handover`() = test {
        open()
        play(text(R.string.sound_glass))
        // The first pass ends; the player taking over reports no usable position yet
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(75))
        // One frame reads the position, the next draws it
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onNode(progressNear(0.25f)).assertExists()
    }

    @Test
    fun `a preview is set up like the alarm, on the media volume`() = test {
        open()
        play(text(R.string.sound_glass))
        val attributes = shadowOf(started!!).audioAttributes
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, attributes.contentType)
        assertEquals(AudioAttributes.USAGE_MEDIA, attributes.usage)
    }

    @Test
    fun `an error shows the play button again`() = test {
        open()
        val glass = text(R.string.sound_glass)
        play(glass)
        shadowOf(started!!).invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription(text(R.string.sounds_play, glass)).assertExists()
        assertFalse(playing)
    }

    @Test
    fun `leaving the app stops the sound`() = test {
        open()
        val glass = text(R.string.sound_glass)
        play(glass)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertFalse(playing)
    }

    @Test
    fun `own sounds can be played once loaded`() = test {
        val doorbell = context.resources.openRawResource(R.raw.sound_glass).readBytes()
        ha.addSound("Doorbell", doorbell)
        ha.addSound("Broken", doorbell, announced = doorbell.copyOf(10))
        open()
        compose
            .onNodeWithContentDescription(text(R.string.sounds_play, "Doorbell"))
            .assertIsEnabled()
        compose
            .onNodeWithContentDescription(text(R.string.sounds_play, "Broken"))
            .assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.sounds_not_loaded)).assertExists()
    }

    @Test
    fun `without own sounds, the page says where to add them`() = test {
        open()
        compose.onNodeWithText(text(R.string.sounds_own_none)).assertExists()
        compose.onNodeWithText(text(R.string.sounds_own_hint)).assertExists()
    }

    @Test
    fun `with own sounds, the page still says where to manage them`() = test {
        ha.addSound("Doorbell", context.resources.openRawResource(R.raw.sound_glass).readBytes())
        open()
        compose.onNodeWithText(text(R.string.sounds_own_none)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.sounds_own_hint)).assertExists()
    }

    @Test
    fun `a sound loaded while the page is open becomes playable`() = test {
        val doorbell = context.resources.openRawResource(R.raw.sound_glass).readBytes()
        // Listed, but its first download is refused: the list stays the same afterwards
        val id =
            ha.addSound("Doorbell", doorbell, announced = doorbell.copyOf(10)).removePrefix("own:")
        open()
        compose.onNodeWithText(text(R.string.sounds_not_loaded)).assertExists()

        // Now HA announces it right, under the same ID
        val fixed = ha.sounds.remove(ha.addSound("Doorbell", doorbell).removePrefix("own:"))!!
        ha.sounds[id] = fixed.first.copy(id = id) to fixed.second
        store.sync()
        settle()
        compose.waitForIdle()
        compose
            .onNodeWithContentDescription(text(R.string.sounds_play, "Doorbell"))
            .assertIsEnabled()
    }

    @Test
    fun `a sound added in HA meanwhile loads by hand`() = test {
        open()
        ha.addSound("Doorbell", context.resources.openRawResource(R.raw.sound_glass).readBytes())
        compose.onNodeWithText(text(R.string.sounds_load)).performScrollTo().performClick()
        settle()
        compose.waitForIdle()
        compose
            .onNodeWithContentDescription(text(R.string.sounds_play, "Doorbell"))
            .assertIsEnabled()
        compose.onNodeWithText(text(R.string.sounds_load_failed)).assertDoesNotExist()
    }

    @Test
    fun `loading by hand without HA says so, and loads once HA answers`() = test {
        open()
        val sound =
            ha.addSound(
                "Doorbell",
                context.resources.openRawResource(R.raw.sound_glass).readBytes(),
            )
        ha.reachable = false
        compose.onNodeWithText(text(R.string.sounds_load)).performScrollTo().performClick()
        settle()
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.sounds_load_failed)).assertExists()

        ha.reachable = true
        retryWork()
        assertTrue(store.loaded(sound.removePrefix("own:")))
    }
}
