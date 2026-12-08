package de.rimuru.avertly.data.alarms

import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

enum class TestPhase {
    IDLE,
    SENDING,
    WAITING,
    /** HA could not be reached or refused; the local test still works. */
    UNREACHABLE,
    /** HA sent it, but no push arrived in time. */
    NOT_ARRIVED,
}

/**
 * The test alarm through Home Assistant: HA sends it like a real alarm, and the test waits until it
 * arrives here, so the whole way is proven. One per screen.
 */
class AlarmTester
@Inject
constructor(
    private val repository: AlarmRepository,
    private val active: ActiveAlarms,
    private val history: AlarmHistory,
) {
    private val state = MutableStateFlow(TestPhase.IDLE)
    val phase: StateFlow<TestPhase> = state.asStateFlow()

    suspend fun run(title: String, text: String) {
        if (state.value == TestPhase.SENDING || state.value == TestPhase.WAITING) return
        state.value = TestPhase.SENDING
        try {
            val alarmId =
                (repository.test(title, text) as? AlarmCall.Done)?.value
                    ?: return run { state.value = TestPhase.UNREACHABLE }
            state.value = TestPhase.WAITING
            val arrived =
                withTimeoutOrNull(ARRIVAL_TIMEOUT_MS) {
                    combine(active.entries, history.entries) { a, h ->
                            a.any { it.alarmId == alarmId } || h.any { it.alarmId == alarmId }
                        }
                        .first { it }
                }
            state.value = if (arrived == true) TestPhase.IDLE else TestPhase.NOT_ARRIVED
        } finally {
            // Left the screen while waiting
            if (state.value == TestPhase.SENDING || state.value == TestPhase.WAITING)
                state.value = TestPhase.IDLE
        }
    }

    private companion object {
        const val ARRIVAL_TIMEOUT_MS = 30_000L
    }
}
