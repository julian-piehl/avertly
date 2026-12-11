package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** An active alarm on this phone, kept until it ends; see docs/technical/android-app.md#alarms. */
@Serializable
data class AlarmEntry(
    val content: AlarmContent,
    /** Unix seconds on this phone's clock. */
    @SerialName("received_at") val receivedAt: Long,
    @SerialName("delay_seconds") val delaySeconds: Long = 0,
    /** When this phone acknowledged it, or learned from HA that it had. */
    @SerialName("acknowledged_at") val acknowledgedAt: Long? = null,
    /** The user's other phone it was acknowledged on, which stopped this one; see the HA switch. */
    @SerialName("acknowledged_elsewhere") val acknowledgedElsewhere: String? = null,
    /** When the alarm screen first showed it. */
    @SerialName("displayed_at") val displayedAt: Long? = null,
    /** Acknowledged and swiped away: its notification stays gone until the alarm ends. */
    val dismissed: Boolean = false,
    /** Rang its sound once through, for an alarm that rings once ([ringsOnce]). */
    @SerialName("rang_out") val rangOut: Boolean = false,
    /** Only on this phone, without HA: the app's own test alarm. Nothing is reported. */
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

    /** When the alarm started, on this phone's clock. */
    val startedAt: Long
        get() = receivedAt - delaySeconds

    /**
     * Until when it may ring: whoever has not heard it by then will not later. The alarm type may
     * shorten it, never lengthen it; ringing once ends earlier, see [rangOut].
     */
    val ringsUntil: Long
        get() {
            val max = AlarmPolicy.maxRingSeconds(level)
            val chosen = content.ringFor?.takeIf { it > 0 }?.toLong() ?: max
            return receivedAt + minOf(chosen, max)
        }

    /** Plays its sound once through instead of looping. */
    val ringsOnce: Boolean
        get() = content.ringFor == 0

    /** When it ends on its own, on this phone's clock, in case the Ended message gets lost. */
    val autoEndsAt: Long?
        get() = content.autoEndAfter?.let { receivedAt - delaySeconds + it }

    /** On this phone, or on another of the user's phones that this one follows. */
    val acknowledged: Boolean
        get() = acknowledgedAt != null || acknowledgedElsewhere != null

    /** The user's other phones that acknowledged, from HA if known. */
    val acknowledgedOn: List<String>
        get() =
            details?.acknowledgedOn?.takeIf { it.isNotEmpty() }
                ?: listOfNotNull(acknowledgedElsewhere)

    fun rings(now: Long): Boolean = !acknowledged && !rangOut && now < ringsUntil
}
