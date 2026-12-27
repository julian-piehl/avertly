package de.rimuru.avertly.data.api

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Answers read only up to a limit, so a server cannot fill the memory. */
class ReadingTest {
    private fun stream(size: Int) = ByteArrayInputStream(ByteArray(size))

    @Test
    fun `at most the limit, cut off there`() {
        assertEquals(10, stream(20_000).readAtMost(10).size)
        assertEquals(5, stream(5).readAtMost(10).size)
    }

    @Test
    fun `within the limit all of it, beyond it nothing`() {
        assertEquals(10, stream(10).readWithin(10)!!.size)
        assertNull(stream(11).readWithin(10))
    }
}
