package de.rimuru.avertly.ui.alarm

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeWithVelocity
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Pocket safety of the acknowledge slider: docs/technical/app/alarming.md#alarm-screen. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SlideToConfirmTest {
    @get:Rule val compose = createComposeRule()

    private var confirmed = 0

    @Before
    fun show() {
        compose.setContent { SlideToConfirm("Acknowledge", { confirmed++ }) }
    }

    private val track
        get() = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

    /** Drags the thumb from its resting place to [fraction] of the track, taking [millis]. */
    private fun TouchInjectionScope.slide(fraction: Float, millis: Long, velocity: Float = 0f) {
        val thumb = Offset(height / 2f, centerY)
        val target = Offset(thumb.x + (width - height) * fraction, centerY)
        swipeWithVelocity(thumb, target, endVelocity = velocity, durationMillis = millis)
    }

    @Test
    fun `sliding all the way confirms once and the thumb comes back`() {
        track.performTouchInput { slide(1f, 600) }
        compose.waitForIdle()
        assertEquals(1, confirmed)

        track.performTouchInput { slide(1f, 600) }
        compose.waitForIdle()
        assertEquals(2, confirmed)
    }

    @Test
    fun `letting go before the end does not confirm`() {
        track.performTouchInput { slide(0.8f, 600) }
        compose.waitForIdle()
        assertEquals(0, confirmed)
    }

    @Test
    fun `a quick flick does not confirm`() {
        track.performTouchInput { slide(0.5f, 100, velocity = 10_000f) }
        compose.waitForIdle()
        assertEquals(0, confirmed)
    }

    @Test
    fun `a tap does not confirm`() {
        track.performClick()
        track.performTouchInput { click(Offset(height / 2f, centerY)) }
        compose.waitForIdle()
        assertEquals(0, confirmed)
    }

    @Test
    fun `screen readers confirm it like a button`() {
        track.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, confirmed)
    }
}
