package de.rimuru.avertly.data.report

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.testing.AppTest
import java.io.File
import java.io.IOException
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Crashes for the bug report and HA's repair issue:
 * docs/technical/system/bug-reports.md#in-the-app.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CrashesTest : AppTest() {
    @Inject lateinit var crashes: Crashes

    private val folder
        get() = CrashRecorder.folder(context)

    private fun crash(time: Long, message: String = "secret") =
        crashOf(IllegalStateException(message, IOException("also secret")), "main", time)

    @Test
    fun `a crash keeps its types and frames, never its messages`() {
        val crash = crash(1)
        assertEquals("java.lang.IllegalStateException", crash.error)
        assertTrue(crash.trace.any { it == "Caused by: java.io.IOException" })
        assertTrue(
            crash.trace.any { it.startsWith("  at de.rimuru.avertly.data.report.CrashesTest") }
        )
        assertFalse(crash.text().contains("secret"))
    }

    @Test
    fun `only the last crashes are kept`() {
        repeat(CrashRecorder.KEEP + 2) { CrashRecorder.write(folder, crash(it + 1L)) }
        assertEquals((3L..7L).toList(), CrashRecorder.read(folder).map { it.time })
    }

    @Test
    fun `a new crash is noted once and sent to HA once`() = test {
        CrashRecorder.write(folder, crash(1000))
        crashes.check()
        assertEquals(1000L, crashes.unseen.value?.time)
        assertEquals(listOf("java.lang.IllegalStateException"), ha.crashes.map { it.error })
        assertEquals(1L, ha.crashes.single().ts)
        // Frames as the spec has them, without the readable text's "at"
        val first = ha.crashes.single().trace!!.lines().first()
        assertTrue(first, first.startsWith("de.rimuru.avertly.data.report.CrashesTest"))

        crashes.markSeen()
        crashes.check()
        assertNull(crashes.unseen.value)
        assertEquals(1, ha.crashes.size)
    }

    @Test
    fun `a crash HA could not hear of is sent at the next start`() = test {
        CrashRecorder.write(folder, crash(1000))
        ha.reachable = false
        crashes.check()
        assertTrue(ha.crashes.isEmpty())
        ha.reachable = true
        crashes.check()
        assertEquals(1, ha.crashes.size)
    }

    @Test
    fun `forgetting the app's data removes them`() = test {
        CrashRecorder.write(folder, crash(1000))
        crashes.clear()
        assertFalse(File(folder, "1000.txt").exists())
    }
}
