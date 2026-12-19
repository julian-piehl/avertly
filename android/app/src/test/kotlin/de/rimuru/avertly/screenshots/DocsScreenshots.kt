package de.rimuru.avertly.screenshots

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarm.AlarmScreen
import de.rimuru.avertly.ui.theme.DarkColors
import de.rimuru.avertly.ui.theme.LightColors
import java.util.SimpleTimeZone
import java.util.TimeZone
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The app's screens for the documentation site, in English, light and dark. Written only by
 * `dev/dev.py screenshots`; a normal test run renders them without saving.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
class DocsScreenshots {
    private val zone = TimeZone.getDefault()

    // The same texts on every run: started 2 minutes ago, at 3:12 by the test's time zone
    private val started = System.currentTimeMillis() / 1000 - 150

    @Before
    fun clock() {
        val day = 24 * 60 * 60 * 1000L
        var offset = ((3 * 60 + 12) * 60 * 1000L - started * 1000 % day) % day
        if (offset > day / 2) offset -= day
        if (offset <= -day / 2) offset += day
        TimeZone.setDefault(SimpleTimeZone(offset.toInt(), "Screenshots"))
    }

    @After fun restore() = TimeZone.setDefault(zone)

    /** Light and dark, without the development build's band: the docs show the app. */
    private fun capture(name: String, content: @Composable () -> Unit) {
        for (dark in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
            captureRoboImage("$name-${if (dark) "dark" else "light"}.png") {
                MaterialTheme(if (dark) DarkColors else LightColors, content = content)
            }
        }
    }

    @Test
    fun alarm() =
        capture("alarm") {
            AlarmScreen(
                pages =
                    listOf(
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
                    ),
                request = null,
                onDisplayed = {},
                onAcknowledge = {},
                onAcknowledgeAll = {},
                onEnd = {},
                onClose = {},
            )
        }
}
