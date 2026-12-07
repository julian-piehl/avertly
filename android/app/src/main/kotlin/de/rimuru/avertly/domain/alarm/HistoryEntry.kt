package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.EndReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An ended alarm, kept for a while; times are Unix seconds, on this phone's clock where local. */
@Serializable
data class HistoryEntry(
    val content: AlarmContent,
    /** Null for an alarm only HA knows of, e.g. one that never reached this phone. */
    @SerialName("received_at") val receivedAt: Long? = null,
    @SerialName("delay_seconds") val delaySeconds: Long = 0,
    @SerialName("displayed_at") val displayedAt: Long? = null,
    @SerialName("acknowledged_at") val acknowledgedAt: Long? = null,
    @SerialName("ended_at") val endedAt: Long,
    @SerialName("end_reason") val endReason: EndReason? = null,
    @SerialName("ended_by") val endedBy: String? = null,
    /** Ended for everyone from this phone. */
    @SerialName("ended_by_me") val endedByMe: Boolean = false,
    val local: Boolean = false,
    val details: Alarm? = null,
) {
    val alarmId: String
        get() = content.alarmId

    /** Completed with what HA knows; HA has the final word on how it ended. */
    fun with(alarm: Alarm): HistoryEntry =
        copy(
            details = alarm,
            endedAt = alarm.ended ?: endedAt,
            endReason = alarm.endReason ?: endReason,
            endedBy = alarm.endedBy ?: endedBy,
            acknowledgedAt = acknowledgedAt ?: if (alarm.acknowledged) alarm.ended else null,
        )

    companion object {
        /** The phone's record of an alarm that just ended. */
        fun of(entry: AlarmEntry, endedAt: Long, endedByMe: Boolean) =
            HistoryEntry(
                content = entry.content,
                receivedAt = entry.receivedAt,
                delaySeconds = entry.delaySeconds,
                displayedAt = entry.displayedAt,
                acknowledgedAt = entry.acknowledgedAt,
                endedAt = endedAt,
                endReason = if (endedByMe) EndReason.APP else null,
                endedByMe = endedByMe,
                local = entry.local,
                details = entry.details,
            )

        /** An ended alarm that HA sent to this installation but the phone has no record of. */
        fun of(alarm: Alarm) =
            HistoryEntry(
                    content =
                        AlarmContent(
                            alarm.alarmId,
                            alarm.alarmType,
                            alarm.level,
                            alarm.title,
                            alarm.text,
                            alarm.started,
                            alarm.autoEndAfter,
                        ),
                    endedAt = alarm.ended ?: alarm.started,
                )
                .with(alarm)
    }
}

/** How long ended alarms stay, like in HA: 7 days, at most 100. */
object HistoryPolicy {
    const val RETENTION_SECONDS = 7 * 24 * 3600L
    const val MAX_ENTRIES = 100

    /** Newest first, without expired ones. */
    fun kept(entries: List<HistoryEntry>, now: Long): List<HistoryEntry> =
        entries
            .filter { it.endedAt > now - RETENTION_SECONDS }
            .sortedByDescending { it.content.started }
            .take(MAX_ENTRIES)

    /** Completes the phone's records with HA's ended alarms and adds those it has no record of. */
    fun merge(entries: List<HistoryEntry>, fromHa: List<Alarm>, now: Long): List<HistoryEntry> {
        val ended = fromHa.filter { it.ended != null }.associateBy { it.alarmId }
        val known = entries.map { entry -> ended[entry.alarmId]?.let(entry::with) ?: entry }
        val ids = known.map { it.alarmId }.toSet()
        return kept(known + ended.values.filter { it.alarmId !in ids }.map(HistoryEntry::of), now)
    }
}
