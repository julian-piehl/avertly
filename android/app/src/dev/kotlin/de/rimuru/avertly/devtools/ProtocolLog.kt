package de.rimuru.avertly.devtools

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a trace is about: one alarm or silent check with all that belongs to it, or one call. */
enum class TraceKind {
    ALARM,
    CHECK,
    /** A push that belongs to no alarm or check, e.g. a pairing code or key rotation. */
    PUSH,
    CALL,
}

data class TraceStep(
    /** Milliseconds since the trace's first step. */
    val offsetMillis: Long,
    val label: String,
    /** Pretty-printed JSON with secrets hidden, or a line about content that is not JSON. */
    val body: String? = null,
)

data class Trace(
    val id: Long,
    val kind: TraceKind,
    /** The alarm or check ID steps are joined by. */
    val key: String?,
    /** Wall clock time of the first step, in epoch milliseconds. */
    val startedAt: Long,
    val startElapsed: Long,
    val steps: List<TraceStep>,
)

/**
 * The development build's protocol: pushes as decrypted and API calls with their bodies, joined by
 * alarm or check, with timings. In memory only, never logged, stored or exported; keys and codes
 * are hidden as they are recorded.
 */
@Singleton
class ProtocolLog @Inject constructor() {
    private val entries = MutableStateFlow<List<Trace>>(emptyList())
    private val ids = AtomicLong()

    /** Newest first. */
    val traces: StateFlow<List<Trace>> = entries

    /**
     * Adds a step to the trace of [key], or starts one of [kind]. [at] is the step's
     * [SystemClock.elapsedRealtime].
     */
    fun add(
        kind: TraceKind,
        key: String?,
        label: String,
        body: String? = null,
        at: Long = SystemClock.elapsedRealtime(),
    ) {
        entries.update { traces ->
            val existing = key?.let { k -> traces.find { it.key == k } }
            if (existing != null) {
                val step = TraceStep(at - existing.startElapsed, label, body)
                traces.map { if (it === existing) it.copy(steps = capped(it.steps + step)) else it }
            } else {
                val wall = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - at)
                val trace =
                    Trace(
                        ids.incrementAndGet(),
                        kind,
                        key,
                        wall,
                        at,
                        listOf(TraceStep(0, label, body)),
                    )
                (listOf(trace) + traces).take(MAX_TRACES)
            }
        }
    }

    /**
     * Adds a step to the trace of [key] if there is one, e.g. what the device did with an alarm.
     */
    fun step(key: String, label: String) {
        if (entries.value.none { it.key == key }) return
        add(TraceKind.ALARM, key, label)
    }

    fun clear() {
        entries.value = emptyList()
    }

    // The first step tells how it started; a long alarm's refreshes would grow it without end
    private fun capped(steps: List<TraceStep>) =
        if (steps.size <= MAX_STEPS) steps
        else listOf(steps.first()) + steps.takeLast(MAX_STEPS - 1)

    companion object {
        const val MAX_TRACES = 200
        const val MAX_STEPS = 100
        const val HIDDEN = "<hidden>"

        /** The installation key and the pairing code; tokens never pass through recorded calls. */
        private val SECRET_FIELDS = setOf("key", "code")

        private val pretty = Json { prettyPrint = true }

        /**
         * [text] pretty-printed with every secret field hidden. Text that is not JSON, e.g. cut off
         * at its size limit, is not shown at all, as a secret in it could not be found.
         */
        fun redacted(text: String): String =
            try {
                pretty.encodeToString(JsonElement.serializer(), hide(Json.parseToJsonElement(text)))
            } catch (_: IllegalArgumentException) {
                "<not readable as JSON, ${text.length} characters>"
            }

        private fun hide(element: JsonElement): JsonElement =
            when (element) {
                is JsonObject ->
                    JsonObject(
                        element.mapValues { (name, value) ->
                            if (name in SECRET_FIELDS) JsonPrimitive(HIDDEN) else hide(value)
                        }
                    )
                is JsonArray -> JsonArray(element.map(::hide))
                else -> element
            }
    }
}
