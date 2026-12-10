package de.rimuru.avertly.ui.setup

import de.rimuru.avertly.data.server.ConnectionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The address step's input and its test result. */
class SetupUiTest {
    private val tested =
        SetupUi(serverInput = "http://ha.local:8123", connection = ConnectionResult.NO_INTEGRATION)

    @Test
    fun `typing another address drops the result of the tested one`() {
        val edited = tested.editServer("http://ha.local:812")

        assertEquals("http://ha.local:812", edited.serverInput)
        assertNull(edited.connection)
    }

    @Test
    fun `a result arriving after the address was changed is not shown for the new one`() {
        val edited = SetupUi(serverInput = "http://other.local:8123")

        assertNull(edited.tested("http://ha.local:8123", ConnectionResult.UNREACHABLE).connection)
    }

    @Test
    fun `the tested address keeps its result`() {
        assertEquals(
            ConnectionResult.UNREACHABLE,
            SetupUi(serverInput = "http://ha.local:8123")
                .tested("http://ha.local:8123", ConnectionResult.UNREACHABLE)
                .connection,
        )
    }
}
