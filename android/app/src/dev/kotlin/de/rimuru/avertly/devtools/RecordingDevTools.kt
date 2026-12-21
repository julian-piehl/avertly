package de.rimuru.avertly.devtools

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.logLine
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import okhttp3.Interceptor

/**
 * Records pushes, calls and alarm steps in the [ProtocolLog], applies the [Faults] and hides the
 * [DevMarks] while asked to.
 */
@Singleton
class RecordingDevTools
@Inject
constructor(
    private val log: ProtocolLog,
    private val faults: Faults,
    marks: DevMarks,
    protocol: ProtocolInterceptor,
    apiFaults: ApiFaultInterceptor,
    revokedLogin: RevokedLoginInterceptor,
    @ApplicationScope scope: CoroutineScope,
) : DevTools {
    override val activeCount: StateFlow<Int> =
        faults.on.map { it.size }.stateIn(scope, SharingStarted.Eagerly, faults.on.value.size)

    override val marksHidden: StateFlow<Boolean> = marks.hidden

    override val pushLateSeconds: Long
        get() =
            when {
                Fault.PUSH_LATE_HOURS in faults -> 2 * 60 * 60L
                Fault.PUSH_LATE_MINUTES in faults -> 2 * 60L
                else -> 0L
            }

    // The protocol records each call's outcome, also one failing before it is sent (no address,
    // the token refresh failed); the faults act where the network would
    override val firstApiInterceptors: List<Interceptor> = listOf(protocol)

    override val lastApiInterceptors: List<Interceptor> = listOf(apiFaults)

    override val plainInterceptors: List<Interceptor> = listOf(revokedLogin)

    /** Joined to its alarm or check. */
    override fun push(receivedAt: Long, decision: PushDecision, message: String?) {
        val (kind, key) =
            when (decision) {
                is PushDecision.Ring -> TraceKind.ALARM to decision.alarm.alarmId
                is PushDecision.Notify -> TraceKind.ALARM to decision.alarm.alarmId
                is PushDecision.End -> TraceKind.ALARM to decision.alarmId
                is PushDecision.AcknowledgedElsewhere -> TraceKind.ALARM to decision.alarmId
                is PushDecision.Check -> TraceKind.CHECK to decision.checkId
                else -> TraceKind.PUSH to null
            }
        log.add(kind, key, "push received", at = receivedAt)
        log.add(
            kind,
            key,
            "push: ${decision.logLine()}",
            message?.let { ProtocolLog.redacted(it) ?: it },
        )
    }

    override fun alarmStep(alarmId: String, step: String) = log.step(alarmId, step)
}

@Module
@InstallIn(SingletonComponent::class)
interface DevToolsModule {
    @Binds fun devTools(tools: RecordingDevTools): DevTools
}
