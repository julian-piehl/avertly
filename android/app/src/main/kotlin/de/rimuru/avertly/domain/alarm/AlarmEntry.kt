package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * An active alarm on this device, kept until it ends; see docs/technical/app/alarming.md#storage.
 */
@Serializable
data class AlarmEntry(
    val content: AlarmContent,
    /** Unix seconds on this device's clock. */
    @SerialName("received_at") val receivedAt: Long,
    @SerialName("delay_seconds") val delaySeconds: Long = 0,
    /** When this device acknowledged it, or learned from HA that it had. */
    @SerialName("acknowledged_at") val acknowledgedAt: Long? = null,
    /**
     * The user's other device it was acknowledged on, which stopped this one; see the HA switch.
     */
    @SerialName("acknowledged_elsewhere") val acknowledgedElsewhere: String? = null,
    /** When the alarm screen first showed it. */
    @SerialName("displayed_at") val displayedAt: Long? = null,
    /** Acknowledged and swiped away: its notification stays gone until the alarm ends. */
    val dismissed: Boolean = false,
    /** Rang its sound once through, for an alarm that rings once ([ringsOnce]). */
    @SerialName("rang_out") val rangOut: Boolean = false,
    /**
     * Silent since another alarm was acknowledged on this device: it stays, waiting to be
     * acknowledged itself, but no longer rings. Alarms that arrive later ring again.
     */
    val silenced: Boolean = false,
    /** Seconds it rang discreetly in calls; they do not count toward its ring time. */
    @SerialName("quiet_seconds") val quietSeconds: Long = 0,
    /** Since when a call keeps it discreet, on this device's clock; null outside a call. */
    @SerialName("quiet_since") val quietSince: Long? = null,
    /** Only on this device, without HA: the app's own test alarm. Nothing is reported. */
    val local: Boolean = false,
    /** From the API; null until fetched or when fetching failed. */
    val details: Alarm? = null,
) {
    val alarmId: String
        get() = content.alarmId

    val level: Level
        get() = content.level

    /** Ending for everyone needs the type's permission from HA; the local test alarm just stops. */
    val canEnd: Boolean
        get() = local || details?.canEnd == true

    /** When the alarm started, on this device's clock. */
    val startedAt: Long
        get() = receivedAt - delaySeconds

    /**
     * Until when it may ring: whoever has not heard it by then will not later. Its `ring_for`, else
     * the level's default, at most [AlarmPolicy.MAX_RING_SECONDS]; ringing once ends earlier, see
     * [rangOut]. Time in calls is added, since it only rang discreetly then.
     */
    val ringsUntil: Long
        get() {
            val chosen =
                content.ringFor?.takeIf { it > 0 }?.toLong()
                    ?: AlarmPolicy.defaultRingSeconds(level)
            return receivedAt + minOf(chosen, AlarmPolicy.MAX_RING_SECONDS) + quietSeconds
        }

    /** Plays its sound once through instead of looping. */
    val ringsOnce: Boolean
        get() = content.ringFor == 0

    /** When it ends on its own, on this device's clock, in case the Ended message gets lost. */
    val autoEndsAt: Long?
        get() = content.autoEndAfter?.let { receivedAt - delaySeconds + it }

    /** On this device, or on another of the user's devices that this one follows. */
    val acknowledged: Boolean
        get() = acknowledgedAt != null || acknowledgedElsewhere != null

    /** The user's other devices that acknowledged, from HA if known. */
    val acknowledgedOn: List<String>
        get() =
            details?.acknowledgedOn?.takeIf { it.isNotEmpty() }
                ?: listOfNotNull(acknowledgedElsewhere)

    /**
     * In a call ([quietSince]) the ring time stands still, so it rings on if it did at the start.
     */
    fun rings(now: Long): Boolean =
        !acknowledged && !rangOut && !silenced && (quietSince ?: now) < ringsUntil

    /**
     * After a call started or ended: the time in a call does not count toward the ring time. An
     * alarm that rings once is not held back; it plays its one discreet round.
     */
    fun inCall(inCall: Boolean, now: Long): AlarmEntry =
        when {
            inCall && quietSince == null && !ringsOnce && rings(now) -> copy(quietSince = now)
            !inCall && quietSince != null ->
                copy(
                    quietSeconds = quietSeconds + (now - quietSince).coerceAtLeast(0),
                    quietSince = null,
                )
            else -> this
        }
}
