package de.rimuru.avertly.ui.alarm

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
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

/** What the alarm screen offers: docs/technical/app/alarming.md#alarm-screen. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class AlarmScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val acknowledged = mutableListOf<String>()
    private val ended = mutableListOf<String>()
    private var acknowledgedAll = 0

    private fun text(id: Int, vararg args: Any) = compose.activity.getString(id, *args)

    private fun alarm(
        title: String,
        canEnd: Boolean = false,
        acknowledged: Boolean = false,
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
                    acknowledgedBy = emptyList(),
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
                onAcknowledgeAll = { acknowledgedAll++ },
                onEnd = { ended += it },
                onClose = {},
            )
        }
    }

    /** Through the slider's accessibility action; the gesture is SlideToConfirmTest's. */
    private fun slide(label: Int) {
        compose
            .onNode(hasAnyChild(hasText(text(label))))
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `one alarm offers acknowledging it, nothing for all`() {
        show(alarm("Fire"))

        compose.onNodeWithText(text(R.string.alarm_acknowledge_all)).assertDoesNotExist()
        slide(R.string.alarm_acknowledge)
        assertEquals(listOf("Fire"), acknowledged)
    }

    @Test
    fun `several alarms can be acknowledged at once`() {
        show(alarm("Fire"), alarm("Water"))

        compose.onNodeWithText(text(R.string.alarm_position, 1, 2)).assertExists()
        slide(R.string.alarm_acknowledge_all)
        assertEquals(1, acknowledgedAll)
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
}
