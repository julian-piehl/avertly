package de.rimuru.avertly.ui.alarm

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every window the alarm screen may get shows the alarm and its actions:
 * docs/technical/app/alarming.md#alarm-screen. Native graphics for real text measurement.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AlarmScreenSizesTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    private fun showsEverything() {
        val content =
            AlarmContent(
                "smoke",
                "type",
                Level.EMERGENCY,
                "Smoke in the kitchen",
                "Kitchen smoke detector. The stove was turned on 40 minutes ago.",
                started = 0,
                icon = "mdi:fire",
            )
        val details =
            Alarm(
                "smoke",
                "type",
                Level.EMERGENCY,
                "Smoke in the kitchen",
                started = 0,
                ended = null,
                canEnd = true,
                acknowledged = false,
                acknowledgedBy = emptyList(),
                acknowledgedOn = emptyList(),
                acknowledgedElsewhere = false,
            )
        compose.setContent {
            AlarmScreen(listOf(AlarmEntry(content, 0, details = details)), null, {}, {}, {}, {}, {})
        }
        compose.onNodeWithText("Smoke in the kitchen").assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.alarm_acknowledge)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.alarm_end)).assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xxhdpi") fun phone() = showsEverything()

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun `small phone`() = showsEverything()

    @Test
    @Config(qualifiers = "w390dp-h844dp-xxhdpi", fontScale = 2.0f)
    fun `largest font`() = showsEverything()

    @Test
    @Config(qualifiers = "w844dp-h390dp-xxhdpi")
    fun `phone in landscape`() = showsEverything()

    @Test @Config(qualifiers = "w800dp-h1280dp-mdpi") fun tablet() = showsEverything()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun `tablet in landscape`() = showsEverything()

    @Test @Config(qualifiers = "w673dp-h841dp-xhdpi") fun `open foldable`() = showsEverything()

    @Test
    @Config(qualifiers = "w340dp-h340dp-xhdpi")
    fun `flip phone's outer screen`() = showsEverything()
}
