package de.rimuru.avertly.devtools

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hiding the dev marks: docs/technical/development/dev-app.md#hide-dev-marks. */
@OptIn(ExperimentalCoroutinesApi::class)
class DevMarksTest {
    private val scope = TestScope()
    private val marks = DevMarks(scope)

    @Test
    fun `shown until hidden, then back on their own after 2 minutes`() {
        assertFalse(marks.hidden.value)

        marks.hide()
        scope.advanceTimeBy(DevMarks.HIDDEN_MILLIS - 1)
        assertTrue(marks.hidden.value)

        scope.advanceTimeBy(1)
        scope.runCurrent()
        assertFalse(marks.hidden.value)
    }

    @Test
    fun `hiding again starts the 2 minutes anew`() {
        marks.hide()
        scope.advanceTimeBy(DevMarks.HIDDEN_MILLIS / 2)
        marks.hide()
        scope.advanceTimeBy(DevMarks.HIDDEN_MILLIS - 1)

        assertTrue(marks.hidden.value)
    }
}
