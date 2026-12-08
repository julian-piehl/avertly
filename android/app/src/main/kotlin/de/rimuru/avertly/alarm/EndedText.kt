package de.rimuru.avertly.alarm

import android.content.res.Resources
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.EndReason

/** How an alarm ended, for its notification and the history; null if unknown. */
fun Resources.endedHow(reason: EndReason?, endedBy: String?): String? =
    when (reason) {
        EndReason.APP -> endedBy?.let { getString(R.string.alarm_ended_by, it) }
        EndReason.AUTO_END -> getString(R.string.alarm_ended_auto)
        EndReason.ACKNOWLEDGED -> getString(R.string.alarm_ended_acknowledged)
        EndReason.ACTION,
        EndReason.SIREN -> getString(R.string.alarm_ended_in_ha)
        null -> null
    }
