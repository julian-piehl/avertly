package de.rimuru.avertly.data.protocol

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Values a newer HA may send: docs/technical/development/releases.md. */
class NewerValuesTest {
    private val alarm =
        """{"alarm_id":"a","alarm_type":"t","level":"%s","title":"Fire","started":1,""" +
            """"ended":2,"can_end":false,"acknowledged":false,"acknowledged_by":[],""" +
            """"acknowledged_on":[],"acknowledged_elsewhere":false,"end_reason":"%s"}"""

    private fun parse(level: String, endReason: String) =
        Json.decodeFromString(Alarm.serializer(), alarm.format(level, endReason))

    @Test
    fun `an unknown level rings as an emergency`() {
        assertEquals(Level.EMERGENCY, parse("critical", "app").level)
    }

    @Test
    fun `an unknown end reason reads as unknown, the alarm stays`() {
        val parsed = parse("alert", "dismissed")
        assertNull(parsed.endReason)
        assertEquals(Level.ALERT, parsed.level)
    }
}
