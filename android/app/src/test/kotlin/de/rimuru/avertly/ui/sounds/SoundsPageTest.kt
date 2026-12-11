package de.rimuru.avertly.ui.sounds

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.data.sounds.SoundUris
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.testing.AppTest
import javax.inject.Inject
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

/** Listening to the sounds alarms can play: docs/technical/android-app.md#alarms. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SoundsPageTest : AppTest() {
    @get:Rule val compose = createComposeRule()

    @Inject lateinit var store: SoundStore
    @Inject lateinit var uris: SoundUris
    @Inject lateinit var soundWork: SoundWork

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private val playing
        get() =
            players.lastOrNull()?.let { shadowOf(it).state == ShadowMediaPlayer.State.STARTED } ==
                true

    private suspend fun TestScope.open() {
        val viewModel = SoundsViewModel(context, store, uris, soundWork)
        compose.setContent { SoundsPage(viewModel) {} }
        settle()
        compose.waitForIdle()
    }

    @Test
    fun `a sound plays until stopped`() = test {
        open()
        val glass = text(R.string.sound_glass)
        compose.onNodeWithContentDescription(text(R.string.sounds_play, glass)).performClick()
        assertEquals(
            DataSource.toDataSource(context, AlarmNotifications.rawSound(context, "sound_glass")),
            shadowOf(players.last()).dataSource,
        )
        compose.onNodeWithContentDescription(text(R.string.sounds_stop, glass)).performClick()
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
}
