package de.rimuru.avertly.data.report

import androidx.core.net.toUri
import de.rimuru.avertly.data.protocol.ReportEntry
import java.time.Instant

/** HA's history for the report, or why it is missing. */
sealed interface HaHistory {
    data class Entries(val entries: List<ReportEntry>) : HaHistory

    data class Missing(val reason: String) : HaHistory
}

/**
 * The bug report as one text (docs/technical/system/bug-reports.md#in-the-app): a summary, the
 * app's state and Android's view of it, crashes and exits, then both histories, oldest first.
 * Everything in it is fit for a public issue; [state] comes with hosts and Wi-Fi names replaced
 * already.
 */
data class Report(
    val created: Long,
    val summary: List<Pair<String, String>>,
    val state: List<Pair<String, String>>,
    val system: List<Pair<String, String>>,
    val crashes: List<Crash>,
    val exits: List<String>,
    val app: List<LogEntry>,
    val ha: HaHistory,
) {
    fun text(): String = buildString {
        appendLine("Avertly bug report, created ${Instant.ofEpochMilli(created)}")
        section("Summary") { pairs(summary) }
        section("State") { pairs(state) }
        section("System") { pairs(system) }
        section("Crashes") {
            if (crashes.isEmpty()) appendLine("none")
            crashes.forEach { appendLine("${Instant.ofEpochMilli(it.time)} ${it.text()}") }
        }
        section("How the app ended (Android)") {
            if (exits.isEmpty()) appendLine("none")
            exits.forEach(::appendLine)
        }
        section("App history") {
            if (app.isEmpty()) appendLine("none")
            app.forEach { appendLine("${Instant.ofEpochMilli(it.time)} ${it.kind}: ${it.detail}") }
        }
        section("Home Assistant history") {
            when (ha) {
                is HaHistory.Missing -> appendLine("missing: ${ha.reason}")
                is HaHistory.Entries -> {
                    if (ha.entries.isEmpty()) appendLine("none")
                    ha.entries.forEach {
                        appendLine("${Instant.ofEpochSecond(it.ts)} ${it.kind}: ${it.detail}")
                    }
                }
            }
        }
    }

    private fun StringBuilder.section(title: String, content: StringBuilder.() -> Unit) {
        appendLine()
        appendLine("## $title")
        content()
    }

    private fun StringBuilder.pairs(pairs: List<Pair<String, String>>) = pairs.forEach { (k, v) ->
        appendLine("$k: $v")
    }

    /** The file name, with the date, so several reports stay apart. */
    fun fileName() = "avertly-report-${Instant.ofEpochMilli(created).toString().take(10)}.txt"
}

/**
 * The bug form on GitHub with the summary filled in; the user sees it before sending. Kept short:
 * GitHub refuses addresses that are too long, the full report goes along as a file.
 */
fun issueUrl(source: String, summary: List<Pair<String, String>>): String =
    "$source/issues/new"
        .toUri()
        .buildUpon()
        .appendQueryParameter("template", ISSUE_TEMPLATE)
        .appendQueryParameter(
            "summary",
            summary.joinToString("\n") { (k, v) -> "$k: $v" }.take(SUMMARY_MAX),
        )
        .build()
        .toString()

private const val ISSUE_TEMPLATE = "bug_report.yml"
private const val SUMMARY_MAX = 1500
