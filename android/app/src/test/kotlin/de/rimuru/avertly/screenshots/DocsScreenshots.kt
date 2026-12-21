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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.TestState
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.HistoryEntry
import de.rimuru.avertly.ui.alarm.AlarmScreen
import de.rimuru.avertly.ui.alarm.LocalFrozenMotion
import de.rimuru.avertly.ui.common.ALARM_COLORS
import de.rimuru.avertly.ui.home.MainContent
import de.rimuru.avertly.ui.theme.DarkColors
import de.rimuru.avertly.ui.theme.LightColors
import java.time.Instant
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
 * The app's screens for the documentation site, in English; light and dark where they differ, the
 * alarm screen once since it looks the same in both. Written only by `dev/dev.py screenshots`,
 * which turns them into WebP; a normal test run renders them without saving.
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

    /**
     * Light and dark, or with [themed] false once, for screens that look the same in both; without
     * the development build's band: the docs show the app.
     */
    private fun capture(name: String, themed: Boolean = true, content: @Composable () -> Unit) {
        for (dark in if (themed) listOf(false, true) else listOf(false)) {
            RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
            val suffix = if (!themed) "" else if (dark) "-dark" else "-light"
            captureRoboImage("$name$suffix.png") {
                // Every moving part of the alarm screen at the same moment, as in its design
                CompositionLocalProvider(LocalFrozenMotion provides FROZEN_AT) {
                    MaterialTheme(if (dark) DarkColors else LightColors, content = content)
                }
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

    @Test fun alarm() = capture("alarm", themed = false) { Alarm(smoke) }

    /** The same alarm after sliding to acknowledge, 27 seconds in: the home page's 03:12:31. */
    @Test
    fun alarmAcknowledged() =
        capture("alarm-acknowledged", themed = false) {
            Alarm(smoke.copy(acknowledgedAt = started + 27))
        }

    private val water =
        entry(
            "water",
            Level.EMERGENCY,
            "Water in the basement",
            "Water sensor basement",
            "mdi:water-alert",
            "blue",
        )

    /** An emergency in blue, one of the home page's alarm types beside [alarm]. */
    @Test fun alarmWater() = capture("alarm-water", themed = false) { Alarm(water) }

    /** Two alarms at once: the row above leads to the second. */
    @Test
    fun alarmSeveral() =
        capture("alarm-several", themed = false) {
            AlarmScreen(
                pages = listOf(smoke, water),
                request = null,
                onDisplayed = {},
                onAcknowledge = {},
                onEnd = {},
                onClose = {},
            )
        }

    /** An emergency in purple, by the cat's standards, for the home page's alarm types. */
    @Test
    fun alarmCat() =
        capture("alarm-cat", themed = false) {
            Alarm(
                entry(
                    "cat",
                    Level.EMERGENCY,
                    "Cat needs attention",
                    "Food bowl only half full",
                    "mdi:cat",
                    "purple",
                )
            )
        }

    /** The site's page-not-found as an alert, started at 4:04 by moving the clock 52 minutes on. */
    @Test
    fun alarmNotFound() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(SimpleTimeZone(zone.rawOffset + 52 * 60 * 1000, "Screenshots"))
        capture("alarm-not-found", themed = false) {
            Alarm(
                entry(
                    "not-found",
                    Level.ALERT,
                    "Page not found",
                    "This page doesn't exist, or it moved",
                    "mdi:map-marker-question",
                    "blue-grey",
                )
            )
        }
    }

    /** An alert in deep orange, for the home page's alarm types. */
    @Test
    fun alarmDoor() =
        capture("alarm-door", themed = false) {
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

    /**
     * The home screen ready for alarms, with the last alarms of a week, for the app's page; at
     * fixed dates in UTC, so a new recording only differs where the screen did.
     */
    @Test
    fun home() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        fun ended(
            id: String,
            level: Level,
            title: String,
            icon: String,
            color: String,
            at: String,
        ) =
            Instant.parse(at).epochSecond.let { started ->
                HistoryEntry(
                    AlarmContent(id, id, level, title, null, started, icon = icon, color = color),
                    receivedAt = started,
                    endedAt = started + 60,
                )
            }
        val history =
            listOf(
                ended(
                    "door",
                    Level.ALERT,
                    "Someone at the door",
                    "mdi:doorbell",
                    "amber",
                    "2026-12-17T09:00:00Z",
                ),
                ended(
                    "washer",
                    Level.INFO,
                    "Washing machine done",
                    "mdi:washing-machine",
                    "blue",
                    "2026-12-16T15:37:00Z",
                ),
                ended(
                    "freezer",
                    Level.ALERT,
                    "Freezer too warm",
                    "mdi:fridge-alert",
                    "cyan",
                    "2026-12-14T17:00:00Z",
                ),
            )
        capture("home") {
            // Room for a status bar, so the frame's rounded corners don't touch the top bar
            Column(Modifier.background(MaterialTheme.colorScheme.surface).padding(top = 16.dp)) {
                MainContent(
                    issues = emptyList(),
                    note = null,
                    checking = false,
                    address =
                        stringResource(R.string.address_reason_home, "http://192.168.1.2:8123"),
                    testState = TestState(),
                    onTest = {},
                    onTestLocked = {},
                    onTestLocally = {},
                    crash = null,
                    onReport = {},
                    onCloseCrash = {},
                    update = null,
                    onOpenUpdate = {},
                    onCloseUpdate = {},
                    onOpenHomeAssistant = {},
                    active = emptyList(),
                    history = history,
                    openHistory = {},
                    openSettings = {},
                    title = "Avertly",
                )
            }
        }
    }

    /** Every alarm color, named as in Home Assistant's dropdown, for the colors page. */
    @Test
    @Config(qualifiers = "en-w2432dp-h1896dp-mdpi")
    fun alarmColors() =
        // Transparent around the devices, so the page's own background shows in either theme
        capture("alarm-colors", themed = false) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                ALARM_COLORS.keys.chunked(7).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        row.forEach { color ->
                            Device(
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
    private fun Device(entry: AlarmEntry, width: Dp, height: Dp) =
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

/** Both rings and the glow under way, the slider's nudge back at rest. */
private const val FROZEN_AT = 2400L
