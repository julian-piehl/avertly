package de.rimuru.avertly.data.state

import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.logLine
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** One received push for the debug screen: what was decided, never what it said. */
data class PushLogEntry(val time: Long, val decision: String)

/** The last pushes since the app started, in memory only. */
@Singleton
class PushLog @Inject constructor() {
    private val entries = MutableStateFlow<List<PushLogEntry>>(emptyList())

    val recent: StateFlow<List<PushLogEntry>> = entries

    fun clear() {
        entries.value = emptyList()
    }

    fun add(time: Long, decision: PushDecision) {
        entries.update { (listOf(PushLogEntry(time, decision.logLine())) + it).take(MAX) }
    }

    private companion object {
        const val MAX = 20
    }
}
