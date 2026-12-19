package de.rimuru.avertly.data.alarms

import javax.inject.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class TestPhase {
    IDLE,
    SENDING,
    /** HA sends it after [TestState.secondsLeft]: time to lock the device. */
    COUNTDOWN,
    WAITING,
    /** HA could not be reached or refused; the local test still works. */
    UNREACHABLE,
    /** HA sent it, but no push arrived in time. */
    NOT_ARRIVED;

    val running
        get() = this == SENDING || this == COUNTDOWN || this == WAITING
}

data class TestState(val phase: TestPhase = TestPhase.IDLE, val secondsLeft: Int = 0)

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
    private val mutable = MutableStateFlow(TestState())
    val state: StateFlow<TestState> = mutable.asStateFlow()

    /**
     * With [locked], HA waits a few seconds before sending, so the device can be locked to see the
     * real full-screen alarm; HA waits rather than the app, which Android may pause once locked.
     */
    suspend fun run(title: String, text: String, locked: Boolean = false) {
        if (mutable.value.phase.running) return
        mutable.value = TestState(TestPhase.SENDING)
        val delaySeconds = if (locked) LOCKED_DELAY_SECONDS else 0
        try {
            val alarmId =
                (repository.test(title, text, delaySeconds) as? AlarmCall.Done)?.value
                    ?: return run { mutable.value = TestState(TestPhase.UNREACHABLE) }
            val arrived = coroutineScope {
                val countdown = launch {
                    for (left in delaySeconds downTo 1) {
                        mutable.value = TestState(TestPhase.COUNTDOWN, left)
                        delay(1_000)
                    }
                    mutable.value = TestState(TestPhase.WAITING)
                }
                withTimeoutOrNull(delaySeconds * 1_000L + ARRIVAL_TIMEOUT_MS) {
                        combine(active.entries, history.entries) { a, h ->
                                a.any { it.alarmId == alarmId } || h.any { it.alarmId == alarmId }
                            }
                            .first { it }
                    }
                    .also { countdown.cancel() }
            }
            mutable.value =
                TestState(if (arrived == true) TestPhase.IDLE else TestPhase.NOT_ARRIVED)
        } finally {
            // Left the screen while waiting
            if (mutable.value.phase.running) mutable.value = TestState()
        }
    }

    private companion object {
        const val ARRIVAL_TIMEOUT_MS = 30_000L
        const val LOCKED_DELAY_SECONDS = 5
    }
}
