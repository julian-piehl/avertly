package de.rimuru.avertly.alarm

import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmHistory
import de.rimuru.avertly.data.alarms.AlarmRepository
import de.rimuru.avertly.data.alarms.AlarmSync
import de.rimuru.avertly.data.alarms.AlarmWork
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.protocol.EndReason
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.devtools.DevTools
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.alarm.HistoryEntry
import de.rimuru.avertly.domain.alarm.HistoryPolicy
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.domain.push.PushState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Owns the active alarms: receives, acknowledges and ends them, reports to HA and keeps the
 * notifications and the ringing service in step. See docs/technical/app/alarming.md#ringing.
 */
@Singleton
class AlarmController
@Inject
constructor(
    private val notifications: AlarmNotifications,
    private val service: ServiceStarter,
    private val alarms: ActiveAlarms,
    private val history: AlarmHistory,
    private val work: AlarmWork,
    private val repository: AlarmRepository,
    private val pushState: PushState,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val devTools: DevTools,
    private val volume: AlarmVolume,
) : AlarmSync {

    suspend fun apply(decision: PushDecision) {
        when (decision) {
            is PushDecision.Ring -> receive(decision.alarm, decision.delaySeconds)
            is PushDecision.Notify -> {
                if (pushState.markShown(decision.alarm.alarmId)) {
                    notifications.showInfo(decision.alarm, decision.delaySeconds)
                }
                work.report(decision.alarm.alarmId, AlarmStatus.DELIVERED, clock.now())
            }
            is PushDecision.End -> ended(decision.alarmId)
            is PushDecision.AcknowledgedElsewhere ->
                acknowledgedElsewhere(decision.alarmId, decision.device)
            // An unknown key leads to a key check, see PushReceiver
            is PushDecision.Ignore,
            is PushDecision.KeyRotation,
            is PushDecision.SoundsChanged,
            is PushDecision.Check,
            is PushDecision.PairingCode -> Unit
        }
    }

    /** Starts ringing; a [local] alarm (the app's test alarm) is never reported to HA. */
    suspend fun receive(content: AlarmContent, delaySeconds: Long, local: Boolean = false) {
        val now = clock.now()
        var added = false
        alarms.update { list ->
            if (list.any { it.alarmId == content.alarmId }) list
            else list + AlarmEntry(content, now, delaySeconds, local = local).also { added = true }
        }
        if (!added) return
        // Ringing first, everything else after
        changed()
        AppLog.event(
            "alarm",
            "${content.alarmId} received, level ${content.level}, delay $delaySeconds s",
        )
        if (local) return
        work.report(content.alarmId, AlarmStatus.DELIVERED, now)
        scope.launch { refresh(content.alarmId) }
        // A late alarm hints at missed messages: other alarms may have ended meanwhile
        if (delaySeconds >= PushHandler.DELAYED_AFTER) work.sync()
    }

    fun ringTest(content: AlarmContent) {
        scope.launch { receive(content, 0, local = true) }
    }

    /**
     * Acknowledges one alarm, and silences the others on this device: each still waits to be
     * acknowledged after it was seen, but the device is quiet. See docs/technical/system/alarms.md.
     */
    suspend fun acknowledge(alarmId: String) {
        val entry = alarms.get(alarmId) ?: return
        if (entry.acknowledged) return
        val now = clock.now()
        alarms.update { list ->
            list.map {
                when {
                    it.alarmId == alarmId -> if (entry.local) it else it.copy(acknowledgedAt = now)
                    it.acknowledged -> it
                    else -> it.copy(silenced = true)
                }
            }
        }
        // Nobody else takes part in the device's own test alarm: seen means done
        if (entry.local) return ended(alarmId, byMe = true)
        changed()
        AppLog.event("alarm", "$alarmId acknowledged")
        work.report(alarmId, AlarmStatus.ACKNOWLEDGED, now)
    }

    /** An alarm that rings once played its sound through: it stays shown, silent. */
    /** A call started or ended; see [AlarmEntry.inCall]. */
    suspend fun callChanged(inCall: Boolean) {
        val now = clock.now()
        if (alarms.entries.value.none { it.inCall(inCall, now) != it }) return
        alarms.update { list -> list.map { it.inCall(inCall, now) } }
    }

    suspend fun rangOut(alarmId: String) {
        alarms.change(alarmId) { it.copy(rangOut = true) }
        changed()
    }

    /** Ends the alarm for everyone, if its type allows it; HA confirms with an Ended message. */
    suspend fun endForEveryone(alarmId: String) {
        val entry = alarms.get(alarmId) ?: return
        if (!entry.canEnd) return
        if (!entry.local) work.end(alarmId)
        ended(alarmId, byMe = true)
    }

    /**
     * The alarm ended for everyone: by HA, auto-end, or on this device ([byMe]). It moves to the
     * history; a short note tells how, with [details] if known or else fetched. Ending it here
     * needs no note.
     */
    suspend fun ended(alarmId: String, byMe: Boolean = false, details: Alarm? = null) {
        val entry = alarms.get(alarmId)
        val now = clock.now()
        if (entry != null) AppLog.event("alarm", "$alarmId ended" + if (byMe) " here" else "")
        alarms.update { list -> list.filterNot { it.alarmId == alarmId } }
        pushState.markEnded(alarmId, now)
        notifications.cancel(alarmId)
        changed()
        // The app's own test alarm is not kept: HA never knew of it
        if (entry == null || entry.local) return
        history.update { list ->
            HistoryPolicy.kept(
                list.filterNot { it.alarmId == alarmId } + HistoryEntry.of(entry, now, byMe),
                now,
            )
        }
        if (byMe) return
        scope.launch { completeEnded(entry, details) }
    }

    private suspend fun completeEnded(entry: AlarmEntry, known: Alarm?) {
        val details =
            (known ?: (repository.details(entry.alarmId) as? AlarmCall.Done)?.value)?.takeIf {
                it.ended != null
            }
        val now = clock.now()
        val autoEnded = (entry.autoEndsAt ?: Long.MAX_VALUE) <= now
        history.update { list ->
            list.map {
                when {
                    it.alarmId != entry.alarmId -> it
                    details != null -> it.with(details)
                    autoEnded -> it.copy(endReason = EndReason.AUTO_END)
                    else -> it
                }
            }
        }
        val reason = details?.endReason ?: EndReason.AUTO_END.takeIf { autoEnded }
        // Ended by our own acknowledgement: the user knows, no note needed
        if (reason == EndReason.ACKNOWLEDGED && entry.acknowledged) return
        notifications.showEnded(entry, reason, details?.endedBy, details?.ended ?: now)
    }

    /** Completes the history with what HA knows, including alarms that never arrived here. */
    suspend fun refreshHistory(): AlarmCall<Unit> {
        history.load()
        return when (val call = repository.history()) {
            is AlarmCall.Done -> {
                history.update { HistoryPolicy.merge(it, call.value, clock.now()) }
                AlarmCall.Done(Unit)
            }
            is AlarmCall.Refused -> call
            AlarmCall.Retry -> AlarmCall.Retry
            AlarmCall.SignedOut -> AlarmCall.SignedOut
        }
    }

    /**
     * A notification was swiped away: an acknowledged alarm may go, one that still waits for
     * acknowledgement comes back. Without [alarmId] the group summary was swiped.
     */
    suspend fun dismissed(alarmId: String?) {
        val entry = alarmId?.let(alarms::get)
        if (entry?.acknowledged == true) alarms.change(entry.alarmId) { it.copy(dismissed = true) }
        changed()
    }

    /** Records that the alarm screen showed it. */
    suspend fun displayed(alarmId: String) {
        val entry = alarms.get(alarmId) ?: return
        if (entry.displayedAt != null) return
        val now = clock.now()
        alarms.change(alarmId) { it.copy(displayedAt = now) }
        AppLog.event("alarm", "$alarmId screen shown")
        if (BuildConfig.DEV_APP) devTools.alarmStep(alarmId, "alarm screen shown")
        if (!entry.local) work.report(alarmId, AlarmStatus.DISPLAYED, now)
    }

    /** Fetches the details: type name, who acknowledged, whether the app may end it. */
    suspend fun refresh(alarmId: String) {
        val entry = alarms.get(alarmId) ?: return
        if (entry.local) return
        // Without details it stays a simple alarm; the sync ends alarms HA does not list
        (repository.details(alarmId) as? AlarmCall.Done)?.let { applyDetails(it.value) }
    }

    /** Stops ringing without reporting: the user already acknowledged on another device. */
    private suspend fun acknowledgedElsewhere(alarmId: String, device: String) {
        val entry = alarms.get(alarmId) ?: return
        if (entry.acknowledged) return
        alarms.change(alarmId) { it.copy(acknowledgedElsewhere = device) }
        changed()
        refresh(alarmId)
    }

    private suspend fun applyDetails(details: Alarm) {
        if (details.ended != null) return ended(details.alarmId, details = details)
        alarms.change(details.alarmId) {
            it.copy(
                details = details,
                acknowledgedAt =
                    it.acknowledgedAt ?: if (details.acknowledged) clock.now() else null,
                // Also when the push got lost
                acknowledgedElsewhere =
                    it.acknowledgedElsewhere
                        ?: details.acknowledgedOn.firstOrNull()?.takeIf {
                            details.acknowledgedElsewhere
                        },
            )
        }
        changed()
    }

    /** Brings the active alarms in line with HA; missed alarms follow the stale-alarm rules. */
    override suspend fun sync(): AlarmCall<Unit> {
        val call =
            when (val result = repository.active()) {
                is AlarmCall.Done -> result
                is AlarmCall.Refused -> return result
                AlarmCall.Retry -> return AlarmCall.Retry
                AlarmCall.SignedOut -> return AlarmCall.SignedOut
            }
        val active = call.value.associateBy { it.alarmId }
        pushState.keepShown(active.keys)
        alarms.entries.value
            .filter { !it.local && it.alarmId !in active }
            .forEach { ended(it.alarmId) }
        val now = clock.now()
        for (alarm in call.value) {
            if (alarms.get(alarm.alarmId) == null) missed(alarm, now)
            applyDetails(alarm)
        }
        return AlarmCall.Done(Unit)
    }

    private suspend fun missed(alarm: Alarm, now: Long) {
        val content = alarm.content
        val delay = maxOf(0, now - alarm.started)
        when {
            alarm.level == Level.INFO || delay > PushHandler.MAX_AGE -> {
                // Shown once, also when the push brought it
                if (pushState.markShown(alarm.alarmId)) {
                    notifications.showInfo(content, delay)
                }
            }
            else -> receive(content, delay)
        }
    }

    /** Deletes all active alarms and the history; ringing stops and every notification goes. */
    suspend fun forgetAll() {
        alarms.update { emptyList() }
        history.update { emptyList() }
        changed()
        notifications.cancelAll()
    }

    /** Loads the stored alarms and brings notifications and ringing in line with them. */
    suspend fun restore() {
        alarms.load()
        // The process died while an alarm rang at full volume, and none rings any more
        if (AlarmPolicy.ringing(alarms.entries.value, clock.now()) == null) volume.restore()
        changed()
    }

    private fun changed() {
        val entries = alarms.entries.value
        val now = clock.now()
        notifications.render(entries, now)
        val ringing = AlarmPolicy.ringing(entries, now) ?: return
        if (!service.startRinging()) notifications.showFallback(ringing)
    }
}
