package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.Level

/** Which alarms show, in which order, and which one rings; see docs/technical/system/alarms.md. */
object AlarmPolicy {
    const val EMERGENCY_RING_SECONDS = 5 * 60L
    const val ALERT_RING_SECONDS = 60L
    /** The longest any alarm rings, as HA allows; a longer `ring_for` is cut to it. */
    const val MAX_RING_SECONDS = 30 * 60L

    /** How long an alarm rings that does not say. */
    fun defaultRingSeconds(level: Level): Long =
        when (level) {
            Level.EMERGENCY -> EMERGENCY_RING_SECONDS
            Level.ALERT -> ALERT_RING_SECONDS
            Level.INFO -> 0
        }

    private fun rank(level: Level) =
        when (level) {
            Level.EMERGENCY -> 2
            Level.ALERT -> 1
            Level.INFO -> 0
        }

    /**
     * The alarm screen's pages: unacknowledged alarms, the highest level first and the newest first
     * within a level. A new alarm of the same or a higher level therefore comes to the front.
     */
    fun shown(entries: List<AlarmEntry>): List<AlarmEntry> =
        entries
            .filterNot { it.acknowledged }
            .sortedWith(
                compareByDescending<AlarmEntry> { rank(it.level) }
                    .thenByDescending { it.receivedAt }
            )

    /**
     * Orders notifications like the alarm screen: unacknowledged first, then by level, the newest
     * first.
     */
    fun sortKey(entry: AlarmEntry): String =
        "${if (entry.acknowledged) 1 else 0}${2 - rank(entry.level)}" +
            (MAX_TIME - entry.receivedAt).coerceAtLeast(0).toString().padStart(11, '0')

    private const val MAX_TIME = 99_999_999_999L

    /** The alarm whose sound plays; null when nothing rings. */
    fun ringing(entries: List<AlarmEntry>, now: Long): AlarmEntry? =
        shown(entries).firstOrNull { it.rings(now) }

    /** Alarms whose auto-end time has passed. */
    fun autoEnded(entries: List<AlarmEntry>, now: Long): List<AlarmEntry> = entries.filter {
        (it.autoEndsAt ?: Long.MAX_VALUE) <= now
    }

    /** The next moment something changes on its own: a ring time runs out or an alarm auto-ends. */
    fun nextChange(entries: List<AlarmEntry>, now: Long): Long? =
        entries
            .flatMap {
                // In a call the ring time stands still: only the call's end changes it
                val ringEnd = it.ringsUntil.takeIf { _ -> it.rings(now) && it.quietSince == null }
                listOfNotNull(ringEnd, it.autoEndsAt)
            }
            .filter { it > now }
            .minOrNull()
}
