package de.rimuru.avertly.data.report

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.protocol.ReportEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The bug report and the bug form: docs/technical/system/bug-reports.md#in-the-app. */
@RunWith(AndroidJUnit4::class)
class ReportTest {
    private val report =
        Report(
            created = 0,
            summary = listOf("app" to "1.0.0 (1)", "crashes_7_days" to "1"),
            state = listOf("paired" to "true"),
            system = listOf("standby_bucket" to "active"),
            crashes =
                listOf(
                    Crash(
                        1000,
                        "java.lang.IllegalStateException",
                        "main",
                        listOf("  at a.B.c(B.kt:1)"),
                    )
                ),
            exits = emptyList(),
            app = listOf(LogEntry(2000, "push", "ring (delay 0 s)")),
            ha = HaHistory.Entries(listOf(ReportEntry(3, "push", "alarm a1 sent"))),
        )

    @Test
    fun `both histories and the crash in one text`() {
        val text = report.text()
        listOf(
                "app: 1.0.0 (1)",
                "paired: true",
                "standby_bucket: active",
                "1970-01-01T00:00:01Z java.lang.IllegalStateException (thread main)\n  at a.B.c(B.kt:1)",
                "## How the app ended (Android)\nnone",
                "1970-01-01T00:00:02Z push: ring (delay 0 s)",
                "1970-01-01T00:00:03Z push: alarm a1 sent",
            )
            .forEach { assertTrue(it, it in text) }
        assertEquals("avertly-report-1970-01-01.txt", report.fileName())
        val missing = report.copy(ha = HaHistory.Missing("HA not reachable")).text()
        assertTrue("## Home Assistant history\nmissing: HA not reachable" in missing)
    }

    @Test
    fun `the bug form gets the summary, short enough for a link`() {
        val url = Uri.parse(issueUrl("https://github.com/owner/repo", report.summary))
        assertEquals("/owner/repo/issues/new", url.path)
        assertEquals("bug_report.yml", url.getQueryParameter("template"))
        assertEquals("app: 1.0.0 (1)\ncrashes_7_days: 1", url.getQueryParameter("summary"))

        val long =
            issueUrl("https://github.com/owner/repo", List(500) { "key$it" to "x".repeat(50) })
        assertTrue(long.length < 8000)
    }
}
