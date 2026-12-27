package de.rimuru.avertly.data.report

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The app's history for the bug report: docs/technical/system/bug-reports.md#in-the-app. */
@RunWith(AndroidJUnit4::class)
class ReportLogTest {
    private fun log(now: Long = 0) =
        ReportLog(ApplicationProvider.getApplicationContext(), CoroutineScope(SupervisorJob()))
            .also { log -> log.now = { now } }

    @Test
    fun `kept across restarts, oldest first, on one line each`() = runBlocking {
        val log = log()
        log.add("push", "ring (delay 0 s)")
        log.add("alarm", "a1\tscreen\nshown")
        log.entries()
        assertEquals(
            listOf(
                LogEntry(0, "push", "ring (delay 0 s)"),
                LogEntry(0, "alarm", "a1 screen shown"),
            ),
            log().entries(),
        )
    }

    private val week = ReportLog.MAX_AGE_DAYS * ReportLog.DAY

    @Test
    fun `only the last entries`() = runBlocking {
        val log = log()
        repeat(ReportLog.MAX + ReportLog.SLACK + 5) { log.add("api", "$it") }
        val kept = log.entries()
        assertEquals(ReportLog.MAX, kept.size)
        assertEquals("${ReportLog.SLACK + 5}", kept.first().detail)
    }

    @Test
    fun `only the entries of the last days`() = runBlocking {
        log().apply { add("app", "started") }.entries()
        assertEquals(emptyList<LogEntry>(), log(now = week + 1).entries())
    }

    @Test
    fun `older entries leave the file with the next one`() = runBlocking {
        log().apply { add("app", "started") }.entries()
        log(now = week + 1).apply { add("app", "started again") }.entries()

        val file =
            File(
                ApplicationProvider.getApplicationContext<Context>().filesDir,
                "report/history.txt",
            )
        assertEquals(listOf("started again"), file.readLines().map { it.substringAfterLast('\t') })
    }

    @Test
    fun `cleared`() = runBlocking {
        val log = log()
        log.add("app", "started")
        log.clear()
        assertEquals(emptyList<LogEntry>(), log.entries())
    }
}
