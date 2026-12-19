package de.rimuru.avertly.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarm.AlarmScreen
import de.rimuru.avertly.ui.common.ALARM_COLORS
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

    private fun entry(
        id: String,
        level: Level,
        title: String,
        text: String?,
        icon: String,
        color: String,
    ) =
        AlarmEntry(
            AlarmContent(id, id, level, title, text, started, icon = icon, color = color),
            receivedAt = started,
        )

    @Composable
    private fun Alarm(entry: AlarmEntry) =
        AlarmScreen(
            pages = listOf(entry),
            request = null,
            onDisplayed = {},
            onAcknowledge = {},
            onAcknowledgeAll = {},
            onEnd = {},
            onClose = {},
        )

    private val smoke =
        entry(
            "smoke",
            Level.EMERGENCY,
            "Smoke in the kitchen",
            "Kitchen smoke detector",
            "mdi:fire",
            "red",
        )

    @Test fun alarm() = capture("alarm") { Alarm(smoke) }

    /** The same alarm after sliding to acknowledge, 27 seconds in: the home page's 03:12:31. */
    @Test
    fun alarmAcknowledged() =
        capture("alarm-acknowledged") { Alarm(smoke.copy(acknowledgedAt = started + 27)) }

    /** An emergency in blue, one of the home page's alarm types beside [alarm]. */
    @Test
    fun alarmWater() =
        capture("alarm-water") {
            Alarm(
                entry(
                    "water",
                    Level.EMERGENCY,
                    "Water in the basement",
                    "Water sensor basement",
                    "mdi:water-alert",
                    "blue",
                )
            )
        }

    /** An alert in cyan, for the home page's alarm types (`info` has no alarm screen). */
    @Test
    fun alarmFreezer() =
        capture("alarm-freezer") {
            Alarm(
                entry(
                    "freezer",
                    Level.ALERT,
                    "Freezer too warm",
                    "Basement freezer at -8 °C",
                    "mdi:fridge-alert",
                    "cyan",
                )
            )
        }

    /** An alert in deep orange, for the home page's alarm types. */
    @Test
    fun alarmDoor() =
        capture("alarm-door") {
            Alarm(
                entry(
                    "burglary",
                    Level.ALERT,
                    "Back door opened",
                    "Nobody is home",
                    "mdi:shield-alert",
                    "deep-orange",
                )
            )
        }

    /** Every alarm color, named as in Home Assistant's dropdown, for the colors page. */
    @Test
    @Config(qualifiers = "en-w2432dp-h1896dp-mdpi")
    fun alarmColors() =
        capture("alarm-colors") {
            Column(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                ALARM_COLORS.keys.chunked(7).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        row.forEach { color ->
                            Phone(
                                entry(color, Level.EMERGENCY, color, null, "mdi:bell-ring", color),
                                320.dp,
                                600.dp,
                            )
                        }
                    }
                }
            }
        }

    @Composable
    private fun Phone(entry: AlarmEntry, width: Dp, height: Dp) =
        Box(
            Modifier.size(width, height)
                .clip(RoundedCornerShape(40.dp))
                .background(Color(0xFF0B0B0B))
                .padding(8.dp)
                .clip(RoundedCornerShape(32.dp))
        ) {
            Alarm(entry)
        }
}
