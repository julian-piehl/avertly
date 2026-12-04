package de.rimuru.avertly.alarm

import de.rimuru.avertly.R
import de.rimuru.avertly.domain.push.PushHandler

/** String resource and amount for the delay hint, or null while the alarm counts as on time. */
fun delayHint(delaySeconds: Long): Pair<Int, Long>? =
    when {
        delaySeconds < PushHandler.DELAYED_AFTER -> null
        delaySeconds < 60 -> R.string.alarm_delayed_seconds to delaySeconds
        else -> R.string.alarm_delayed to delaySeconds / 60
    }
