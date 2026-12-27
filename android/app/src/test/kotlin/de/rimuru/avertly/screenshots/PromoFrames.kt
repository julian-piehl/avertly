package de.rimuru.avertly.screenshots

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarm.AlarmMotion
import de.rimuru.avertly.ui.alarm.AlarmScreen
import de.rimuru.avertly.ui.theme.DarkColors
import java.io.File
import java.util.TimeZone
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The frames of a short clip for posts about Avertly: the smoke alarm rings, the thumb nudges, it
 * is dragged across and the alarm is acknowledged. The app's own motion on the test clock, 30
 * frames a second, into `build/promo/frames`; `dev/promo_media.py` makes the clip from them. Only
 * when Roborazzi records, so a normal test run skips it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp-xhdpi")
class PromoFrames {
    @get:Rule val compose = createComposeRule()

    private val zone = TimeZone.getDefault()

    @After fun restore() = TimeZone.setDefault(zone)

    private var frame = 0

    // Absolute: Roborazzi puts relative paths below its own build folder
    private val frames = File("build/promo/frames").absoluteFile

    private fun shot() =
        compose.onRoot().captureRoboImage(File(frames, "f%04d.png".format(frame++)))

    private fun step() = compose.mainClock.advanceTimeBy(FRAME_MS)

    @Test
    fun frames() {
        assumeTrue(System.getProperty("roborazzi.test.record") == "true")
        val started = System.currentTimeMillis() / 1000 - 150
        setNightClock(started)
        val smoke =
            AlarmEntry(
                AlarmContent(
                    "smoke",
                    "smoke",
                    Level.EMERGENCY,
                    "Smoke in the kitchen",
                    "Kitchen smoke detector",
                    started,
                    icon = "mdi:fire",
                    color = "red",
                ),
                receivedAt = started,
            )
        var pages by mutableStateOf(listOf(smoke))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(DarkColors) {
                AlarmScreen(
                    pages = pages,
                    request = null,
                    onDisplayed = {},
                    onAcknowledge = {
                        pages = pages.map { it.copy(acknowledgedAt = started + 150) }
                    },
                    onEnd = {},
                    onClose = {},
                )
            }
        }

        // Both rings out first, then a stretch that holds the thumb's next nudge
        compose.mainClock.advanceTimeBy(SETTLE_MS)
        repeat(((AlarmMotion.NUDGE_MS + 1700 - SETTLE_MS) / FRAME_MS).toInt()) {
            shot()
            step()
        }

        // Dragged across, eased in and out, then let go
        val track =
            compose.onNodeWithContentDescription("Acknowledge").fetchSemanticsNode().boundsInRoot
        val from = track.left + track.height / 2
        val to = track.right - track.height / 2
        compose.onRoot().performTouchInput { down(Offset(from, track.center.y)) }
        for (i in 1..DRAG_FRAMES) {
            val t = i.toFloat() / DRAG_FRAMES
            val eased = if (t < 0.5f) 2 * t * t else 1 - 2 * (1 - t) * (1 - t)
            compose.onRoot().performTouchInput {
                moveTo(Offset(from + (to - from) * eased, track.center.y))
            }
            step()
            shot()
        }
        compose.onRoot().performTouchInput { up() }

        repeat(ACKNOWLEDGED_FRAMES) {
            step()
            shot()
        }
    }
}

private const val FRAME_MS = 33L
private const val SETTLE_MS = 4000L
private const val DRAG_FRAMES = 27
private const val ACKNOWLEDGED_FRAMES = 55
