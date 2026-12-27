package de.rimuru.avertly.ui.alarm

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the alarm screen offers: docs/technical/app/alarming.md#alarm-screen. */
// Native graphics: real text measurement, so long texts wrap and scroll as on a device
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AlarmScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val acknowledged = mutableListOf<String>()
    private val ended = mutableListOf<String>()

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private fun alarm(
        title: String,
        canEnd: Boolean = false,
        acknowledged: Boolean = false,
        typeName: String? = null,
        acknowledgedBy: List<String> = emptyList(),
    ) =
        AlarmEntry(
            AlarmContent(title, "type", Level.EMERGENCY, title, started = 0),
            0,
            acknowledgedAt = if (acknowledged) 1 else null,
            details =
                Alarm(
                    title,
                    "type",
                    Level.EMERGENCY,
                    title,
                    started = 0,
                    ended = null,
                    canEnd = canEnd,
                    acknowledged = acknowledged,
                    alarmTypeName = typeName,
                    acknowledgedBy = acknowledgedBy,
                    acknowledgedOn = emptyList(),
                    acknowledgedElsewhere = false,
                ),
        )

    private var pages by mutableStateOf(emptyList<AlarmEntry>())

    private fun show(vararg alarms: AlarmEntry, request: AlarmRequest? = null) {
        pages = alarms.toList()
        compose.setContent {
            AlarmScreen(
                pages,
                request,
                onDisplayed = {},
                onAcknowledge = { acknowledged += it },
                onEnd = { ended += it },
                onClose = {},
            )
        }
    }

    /** Through the slider's accessibility action; the gesture is SlideToConfirmTest's. */
    private fun slide(label: Int) {
        compose
            .onNode(hasContentDescription(text(label)))
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `one alarm offers acknowledging it, no way to others`() {
        show(alarm("Fire"))

        compose.onNodeWithText(text(R.string.alarm_next)).assertDoesNotExist()
        slide(R.string.alarm_acknowledge)
        assertEquals(listOf("Fire"), acknowledged)
    }

    @Test
    fun `with several alarms, each is acknowledged on its own, after moving to it`() {
        show(alarm("Fire"), alarm("Water"))

        compose.onNodeWithText(text(R.string.alarm_position, 1, 2)).assertExists()
        compose.onNodeWithText(text(R.string.alarm_previous)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.alarm_next)).performClick()
        compose.onNodeWithText(text(R.string.alarm_position, 2, 2)).assertExists()
        // Moving on acknowledged nothing
        assertEquals(emptyList<String>(), acknowledged)

        slide(R.string.alarm_acknowledge)
        assertEquals(listOf("Water"), acknowledged)
        compose.onNodeWithText(text(R.string.alarm_next)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.alarm_previous)).performClick()
        compose.onNodeWithText(text(R.string.alarm_position, 1, 2)).assertExists()
    }

    @Test
    fun `ending for everyone asks first`() {
        show(alarm("Fire", canEnd = true))

        compose.onNodeWithText(text(R.string.alarm_end)).performClick()
        compose.onNodeWithText(text(R.string.cancel)).performClick()
        assertEquals(emptyList<String>(), ended)

        compose.onNodeWithText(text(R.string.alarm_end)).performClick()
        compose.onNodeWithText(text(R.string.alarm_end_confirm, "Fire")).assertExists()
        compose.onAllNodes(hasText(text(R.string.alarm_end)))[1].performClick()
        // The sheet slides away before the alarm ends
        compose.waitForIdle()
        assertEquals(listOf("Fire"), ended)
    }

    @Test
    fun `an alarm type that forbids ending offers no end`() {
        show(alarm("Fire", canEnd = false))

        compose.onNodeWithText(text(R.string.alarm_end)).assertDoesNotExist()
    }

    @Test
    fun `opened to end it from the notification, it asks right away`() {
        show(alarm("Fire", canEnd = true), request = AlarmRequest("Fire", confirmEnd = true))

        compose.onNodeWithText(text(R.string.alarm_end_confirm, "Fire")).assertExists()
    }

    @Test
    fun `an acknowledged alarm can only be closed`() {
        show(alarm("Fire", acknowledged = true))

        compose.onNodeWithText(text(R.string.alarm_acknowledge)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.alarm_close)).assertExists()
    }

    @Test
    fun `a new alarm comes to the front with a hint`() {
        show(alarm("Fire"))

        pages = listOf(alarm("Water"), alarm("Fire"))

        compose.onNodeWithText(text(R.string.alarm_new)).assertExists()
        compose.onNodeWithText("Water").assertExists()
    }

    @Test
    fun `the shown alarm stays shown when another ends`() {
        show(alarm("Fire"), alarm("Water"), alarm("Smoke"), alarm("Gas"))
        compose.onNodeWithText(text(R.string.alarm_next)).performClick()
        compose.onNodeWithText(text(R.string.alarm_next)).performClick()

        compose.onNodeWithText(text(R.string.alarm_position, 3, 4)).assertExists()

        pages = listOf(alarm("Fire"), alarm("Smoke"), alarm("Gas"))

        compose.onNodeWithText(text(R.string.alarm_position, 2, 3)).assertExists()
        slide(R.string.alarm_acknowledge)
        assertEquals(listOf("Smoke"), acknowledged)
    }

    @Test
    fun `an alarm first again because the one before ended is not new`() {
        show(alarm("Fire"), alarm("Water"))

        pages = listOf(alarm("Water"))

        compose.onNodeWithText(text(R.string.alarm_new)).assertDoesNotExist()
    }

    @Test
    fun `the level line names the alarm type once it is known`() {
        show(alarm("Smoke", typeName = "Fire"))

        compose.onNodeWithText(text(R.string.alarm_level_emergency) + " · Fire").assertExists()
    }

    @Test
    fun `who acknowledged shows in one line`() {
        show(alarm("Fire", acknowledged = true, acknowledgedBy = listOf("Anna")))

        compose.onNodeWithText(text(R.string.alarm_acknowledged_by_you_and, "Anna")).assertExists()
    }

    @Test
    fun `a text that does not fit offers to show more`() {
        show(
            alarm("Fire").let {
                it.copy(content = it.content.copy(text = "A long line. ".repeat(80)))
            }
        )

        compose.onNodeWithContentDescription(text(R.string.alarm_show_more)).assertExists()
    }

    /**
     * The text keeps its width whether it scrolls or not, so it can't wrap into fitting once
     * scrolled: on a device, such a text first showed as scrolling and rearranged at the first
     * touch.
     */
    @Test
    fun `a long text stays as it is when scrolled`() {
        var width by mutableStateOf(320.dp)
        val text =
            "The leak sensor under the boiler reports water, turn off the main valve. ".repeat(4)
        val long =
            alarm("Water under the boiler in the basement").let {
                it.copy(content = it.content.copy(text = text))
            }
        compose.setContent {
            Box(Modifier.width(width).height(760.dp)) {
                AlarmScreen(listOf(long), null, {}, {}, {}, {})
            }
        }
        for (each in 320..440 step 8) {
            width = each.dp
            compose.waitForIdle()
            val before = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            compose.onNodeWithText(text).performTouchInput { swipeUp(centerY, centerY - 40f) }
            compose.waitForIdle()
            val after = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
            assertEquals("$each dp wide", before.width, after.width)
            assertEquals("$each dp wide", before.height, after.height)
        }
    }

    @Test
    fun `a short alarm offers nothing to scroll`() {
        show(alarm("Fire"))

        compose.onNodeWithContentDescription(text(R.string.alarm_show_more)).assertDoesNotExist()
    }
}
