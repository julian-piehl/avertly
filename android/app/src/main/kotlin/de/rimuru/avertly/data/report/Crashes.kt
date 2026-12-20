package de.rimuru.avertly.data.report

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmRepository
import de.rimuru.avertly.data.protocol.CrashReport
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** A crash of the app: the error's type and frames, never its message, which may hold data. */
data class Crash(val time: Long, val error: String, val thread: String, val trace: List<String>) {
    fun text() = (listOf("$error (thread $thread)") + trace).joinToString("\n")
}

/** The frames of [e] and its causes, innermost first, at most [CrashRecorder.FRAMES] each. */
internal fun crashOf(e: Throwable, thread: String, time: Long): Crash {
    val trace = buildList {
        var current: Throwable? = e
        var depth = 0
        while (current != null && depth++ < CrashRecorder.CAUSES) {
            if (current !== e) add("Caused by: ${current::class.java.name}")
            current.stackTrace.take(CrashRecorder.FRAMES).forEach { add("  at $it") }
            current = current.cause.takeIf { it !== current }
        }
    }
    return Crash(time, e::class.java.name, thread, trace)
}

/**
 * Writes a crash to a file while the process dies, then lets Android crash the app as before.
 * Installed first thing, so it holds no dependencies.
 */
object CrashRecorder {
    internal const val FRAMES = 30
    internal const val CAUSES = 5
    internal const val KEEP = 5

    internal fun folder(context: Context) = File(context.filesDir, "report/crashes")

    fun install(context: Context) {
        val folder = folder(context)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                write(folder, crashOf(e, thread.name, System.currentTimeMillis()))
            } catch (_: Throwable) {
                // Recording must never stand in the way of the crash itself
            }
            previous?.uncaughtException(thread, e)
        }
    }

    internal fun write(folder: File, crash: Crash) {
        folder.mkdirs()
        File(folder, "${crash.time}.txt")
            .writeText("${crash.thread}\n${crash.error}\n" + crash.trace.joinToString("\n"))
        folder
            .listFiles { f -> f.name.endsWith(".txt") }
            ?.sortedBy { it.name }
            ?.dropLast(KEEP)
            ?.forEach { it.delete() }
    }

    internal fun read(folder: File): List<Crash> =
        folder
            .listFiles { f -> f.name.endsWith(".txt") }
            .orEmpty()
            .mapNotNull { file ->
                val time = file.name.removeSuffix(".txt").toLongOrNull() ?: return@mapNotNull null
                val lines = runCatching { file.readLines() }.getOrNull() ?: return@mapNotNull null
                if (lines.size < 2) null else Crash(time, lines[1], lines[0], lines.drop(2))
            }
            .sortedBy { it.time }
}

/**
 * The recorded crashes: shown in the bug report, noted once on the home screen, and sent to HA once
 * for the admin's repair issue (docs/technical/system/bug-reports.md#in-the-app).
 */
@Singleton
class Crashes
@Inject
constructor(
    @param:ApplicationContext context: Context,
    private val repository: AlarmRepository,
) {
    private val folder = CrashRecorder.folder(context)
    private val seenFile = File(folder, "seen")
    private val sentFile = File(folder, "sent")
    private val _unseen = MutableStateFlow<Crash?>(null)

    /** The newest crash not yet noted on the home screen. */
    val unseen: StateFlow<Crash?> = _unseen

    suspend fun all(): List<Crash> = withContext(Dispatchers.IO) { CrashRecorder.read(folder) }

    /** At start: notes new crashes, adds them to the history and tells HA. */
    suspend fun check() {
        val crashes = all()
        val seen = withContext(Dispatchers.IO) { mark(seenFile) }
        _unseen.value = crashes.lastOrNull()?.takeIf { it.time > seen }
        val sent = withContext(Dispatchers.IO) { mark(sentFile) }
        val new = crashes.filter { it.time > sent }
        if (new.isEmpty()) return
        new.forEach { AppLog.event("crash", it.error) }
        val last = new.last()
        val report =
            CrashReport(
                ts = last.time / 1000,
                error = last.error.take(ERROR_MAX),
                // As the spec has it: frames only, without the "at" of the readable text
                trace =
                    last.trace.joinToString("\n") { it.trim().removePrefix("at ") }.take(TRACE_MAX),
            )
        // An integration without the endpoint refuses it; only a call that may work later retries
        if (repository.reportCrash(report) != AlarmCall.Retry) {
            withContext(Dispatchers.IO) { setMark(sentFile, last.time) }
        }
    }

    suspend fun markSeen() {
        val crash = _unseen.value ?: return
        _unseen.value = null
        withContext(Dispatchers.IO) { setMark(seenFile, crash.time) }
    }

    suspend fun clear() =
        withContext(Dispatchers.IO) {
            folder.deleteRecursively()
            _unseen.value = null
        }

    private fun mark(file: File) = runCatching { file.readText().trim().toLong() }.getOrDefault(0L)

    private fun setMark(file: File, time: Long) {
        folder.mkdirs()
        file.writeText(time.toString())
    }

    private companion object {
        // spec: CrashReport
        const val ERROR_MAX = 200
        const val TRACE_MAX = 4000
    }
}
