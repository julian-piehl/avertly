package de.rimuru.avertly.data.sounds

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The check every own sound passes before the device keeps it: docs/technical/system/sounds.md. */
@RunWith(AndroidJUnit4::class)
class OggOpusTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    // Made by the same ffmpeg settings as the integration's re-encoding: one second, mono
    private val sound = context.resources.openRawResource(R.raw.sound_falling_tone).readBytes()

    /** Where each page starts. */
    private fun pages(bytes: ByteArray): List<Int> {
        val starts = mutableListOf<Int>()
        var page = 0
        while (page < bytes.size) {
            starts += page
            val segments = bytes[page + 26].toInt() and 0xFF
            page +=
                27 + segments + (0 until segments).sumOf { bytes[page + 27 + it].toInt() and 0xFF }
        }
        return starts
    }

    @Test
    fun `a mono Ogg Opus stream and its length`() {
        assertEquals(1.0, OggOpus.seconds(sound)!!, 0.01)
    }

    @Test
    fun `anything around the stream is refused`() {
        assertNull(OggOpus.seconds(sound + "<html>".toByteArray()))
        assertNull(OggOpus.seconds("ID3".toByteArray() + sound))
        assertNull(OggOpus.seconds(sound.copyOf(sound.size - 1)))
        assertNull(OggOpus.seconds(ByteArray(0)))
    }

    @Test
    fun `a second stream is refused`() {
        val other = sound.copyOf()
        // Every page's serial number
        pages(other).forEach { other[it + 14] = (other[it + 14] + 1).toByte() }
        assertNull(OggOpus.seconds(sound + other))
    }

    @Test
    fun `a stream without a length is refused`() {
        val unknown = sound.copyOf()
        // The last page's granule position, -1: no position
        val last = pages(unknown).last()
        (6 until 14).forEach { unknown[last + it] = 0xFF.toByte() }
        assertNull(OggOpus.seconds(unknown))
    }

    @Test
    fun `only Opus in mono`() {
        val first = 27 + (sound[26].toInt() and 0xFF)
        assertNull(OggOpus.seconds(sound.copyOf().also { it[first] = 'X'.code.toByte() }))
        assertNull(OggOpus.seconds(sound.copyOf().also { it[first + 9] = 2 }))
    }
}
