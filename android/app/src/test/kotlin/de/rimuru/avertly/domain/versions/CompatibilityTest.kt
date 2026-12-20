package de.rimuru.avertly.domain.versions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/technical/development/releases.md */
class CompatibilityTest {
    @Test
    fun `versions compare number by number, ignoring a suffix`() {
        assertTrue(Compatibility.compare("1.10.0", "1.9.2") > 0)
        assertTrue(Compatibility.compare("1.2", "1.2.1") < 0)
        assertEquals(0, Compatibility.compare("1.2.0-debug", "1.2.0"))
    }

    @Test
    fun `a newer integration is an update, an older one is fine`() {
        assertEquals(Compatibility.UPDATE_AVAILABLE, Compatibility.of("1.2.0", "1.3.0", "1.0.0"))
        assertEquals(Compatibility.COMPATIBLE, Compatibility.of("1.3.0", "1.2.0", "1.0.0"))
    }

    @Test
    fun `below the other side's minimum is incompatible, in both directions`() {
        assertEquals(Compatibility.APP_TOO_OLD, Compatibility.of("1.0.0", "2.0.0", "2.0.0"))
        assertEquals(
            Compatibility.INTEGRATION_TOO_OLD,
            Compatibility.of("2.0.0", "1.0.0", "1.0.0", minIntegration = "2.0.0"),
        )
    }

    @Test
    fun `without an answer from HA it counts as compatible`() {
        assertEquals(Compatibility.COMPATIBLE, Compatibility.of("1.0.0", null, null))
    }
}
