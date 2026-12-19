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
