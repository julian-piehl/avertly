package de.rimuru.avertly.alarm

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.domain.push.PushDecision
import javax.inject.Inject
import javax.inject.Singleton

/** Carries out push decisions: ring through the service, fall back to the notification channel. */
@Singleton
class AlarmController
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val notifications: AlarmNotifications,
    private val activeAlarm: ActiveAlarmState,
) {
    fun apply(decision: PushDecision) {
        when (decision) {
            is PushDecision.Ring -> ring(decision.alarm, decision.delaySeconds)
            is PushDecision.Notify -> notifications.showInfo(decision.alarm, decision.delaySeconds)
            is PushDecision.End -> stop(decision.alarmId)
            is PushDecision.Ignore,
            is PushDecision.PairingCode -> Unit
        }
    }

    fun ring(alarm: AlarmContent, delaySeconds: Long) {
        try {
            ContextCompat.startForegroundService(
                context,
                AlarmService.ringIntent(context, alarm, delaySeconds),
            )
        } catch (_: IllegalStateException) {
            // Includes ForegroundServiceStartNotAllowedException
            activeAlarm.set(ActiveAlarm(alarm, delaySeconds))
            notifications.showFallback(alarm, delaySeconds)
        }
    }

    /** Ends the alarm locally: service, fallback notification and alarm screen. */
    fun stop(alarmId: String) {
        val active = activeAlarm.current.value
        if (active?.alarm?.alarmId == alarmId) {
            context.stopService(Intent(context, AlarmService::class.java))
            activeAlarm.set(null)
        }
        notifications.cancel(alarmId)
    }
}
