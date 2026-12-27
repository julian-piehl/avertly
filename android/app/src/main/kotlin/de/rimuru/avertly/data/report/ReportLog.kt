package de.rimuru.avertly.data.report

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.di.ApplicationScope
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One thing that happened, with its time in milliseconds. */
data class LogEntry(val time: Long, val kind: String, val detail: String)

/**
 * What happened lately, for the bug report (docs/technical/security.md#bug-reports): the last [MAX]
 * entries of the last [MAX_AGE_DAYS] days in a file, so nothing of it stays in memory. Only types,
 * IDs, states and times go in, never contents, names or addresses.
 */
@Singleton
class ReportLog
@Inject
constructor(
    @param:ApplicationContext context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val file = File(context.filesDir, "report/history.txt")
    // One at a time and in order
    private val io = Dispatchers.IO.limitedParallelism(1)
    // Lines in the file, known from the first write on
    private var lines = -1

    internal var now: () -> Long = System::currentTimeMillis

    /** Written in the background, so an alarm never waits for it. */
    fun add(kind: String, detail: String) {
        val entry = LogEntry(now(), kind, detail)
        scope.launch(io) { append(entry) }
    }

    /** Oldest first. */
    suspend fun entries(): List<LogEntry> = withContext(io) { read() }

    suspend fun clear() =
        withContext(io) {
            file.delete()
            lines = 0
        }

    private fun append(entry: LogEntry) {
        try {
            file.parentFile?.mkdirs()
            // Trimmed at the first entry of a process, so nothing older stays on disk, and now and
            // then instead of on every entry
            if (lines < 0) trim()
            file.appendText(encode(entry))
            if (++lines > MAX + SLACK) trim()
        } catch (e: Exception) {
            Log.w(TAG, "Not written: ${e::class.simpleName}")
        }
    }

    private fun trim() {
        val kept = read()
        file.writeText(kept.joinToString("") { encode(it) })
        lines = kept.size
    }

    private fun read(): List<LogEntry> {
        if (!file.exists()) return emptyList()
        val since = now() - MAX_AGE_DAYS * DAY
        return file
            .readLines()
            .mapNotNull { line ->
                val parts = line.split('\t', limit = 3)
                val time = parts.firstOrNull()?.toLongOrNull()
                if (parts.size == 3 && time != null) LogEntry(time, parts[1], parts[2]) else null
            }
            .filter { it.time >= since }
            .takeLast(MAX)
    }

    private fun encode(entry: LogEntry) =
        "${entry.time}\t${entry.kind.oneLine()}\t${entry.detail.oneLine()}\n"

    private fun String.oneLine() = replace(Regex("[\t\r\n]+"), " ")

    internal companion object {
        const val MAX = 1000
        const val MAX_AGE_DAYS = 7L
        const val SLACK = 100
        const val DAY = 24 * 60 * 60 * 1000L
        const val TAG = "ReportLog"
    }
}

/**
 * Logcat and the bug report's history in one: what is logged here must be fit for a public issue,
 * so only types, IDs, states and times.
 */
object AppLog {
    @Volatile private var log: ReportLog? = null

    fun attach(log: ReportLog) {
        this.log = log
    }

    /** Something that happened, e.g. a push and what was decided. */
    fun event(kind: String, detail: String) {
        log?.add(kind, detail)
    }

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        log?.add(tag, message)
    }

    fun w(tag: String, message: String) {
        Log.w(tag, message)
        log?.add(tag, "warning: $message")
    }

    fun e(tag: String, message: String) {
        Log.e(tag, message)
        log?.add(tag, "error: $message")
    }
}
