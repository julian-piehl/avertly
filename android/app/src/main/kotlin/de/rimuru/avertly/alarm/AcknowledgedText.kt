package de.rimuru.avertly.alarm

import android.content.res.Resources
import de.rimuru.avertly.R
import de.rimuru.avertly.domain.alarm.AlarmEntry

/**
 * "Acknowledged by you" on this device, or on which of the user's other devices; null if neither.
 */
fun Resources.acknowledgedByYou(entry: AlarmEntry): String? =
    when {
        entry.acknowledgedAt != null -> getString(R.string.alarm_acknowledged_by_you)
        entry.acknowledgedOn.isNotEmpty() ->
            getString(R.string.alarm_acknowledged_on, entry.acknowledgedOn.joinToString())
        else -> null
    }

/** Who else acknowledged; null if nobody. */
fun Resources.acknowledgedByOthers(entry: AlarmEntry): String? =
    entry.details
        ?.acknowledgedBy
        ?.takeIf { it.isNotEmpty() }
        ?.let { getString(R.string.alarm_acknowledged_by, it.joinToString()) }

/**
 * Everyone who acknowledged, for the alarm screen: "Acknowledged by you and Anna" in one line when
 * it was this device, else [acknowledgedByYou] and [acknowledgedByOthers] one below the other; null
 * if nobody.
 */
fun Resources.acknowledgedLine(entry: AlarmEntry): String? {
    val others = entry.details?.acknowledgedBy.orEmpty()
    if (entry.acknowledgedAt != null && others.isNotEmpty())
        return getString(R.string.alarm_acknowledged_by_you_and, others.joinToString())
    return listOfNotNull(acknowledgedByYou(entry), acknowledgedByOthers(entry))
        .takeIf { it.isNotEmpty() }
        ?.joinToString("\n")
}
