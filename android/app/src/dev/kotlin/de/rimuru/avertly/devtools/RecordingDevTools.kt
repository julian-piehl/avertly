package de.rimuru.avertly.devtools

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.logLine
import javax.inject.Inject
import okhttp3.Interceptor

/** Records pushes, calls and alarm steps in the [ProtocolLog]. */
class RecordingDevTools
@Inject
constructor(private val log: ProtocolLog, interceptor: ProtocolInterceptor) : DevTools {
    override val apiInterceptor: Interceptor = interceptor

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
