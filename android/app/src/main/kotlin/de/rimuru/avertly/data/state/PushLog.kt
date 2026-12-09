package de.rimuru.avertly.data.state

import de.rimuru.avertly.domain.push.PushDecision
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

    fun add(time: Long, decision: PushDecision) {
        val summary =
            when (decision) {
                is PushDecision.Ring -> "ring (delay ${decision.delaySeconds} s)"
                is PushDecision.Notify -> "notify (delay ${decision.delaySeconds} s)"
                is PushDecision.End -> "end"
                is PushDecision.AcknowledgedElsewhere -> "acknowledged elsewhere"
                is PushDecision.PairingCode -> "pairing code"
                is PushDecision.KeyRotation -> "key rotation"
                is PushDecision.Ignore -> "ignored: ${decision.reason}"
            }
        entries.update { (listOf(PushLogEntry(time, summary)) + it).take(MAX) }
    }

    private companion object {
        const val MAX = 20
    }
}
