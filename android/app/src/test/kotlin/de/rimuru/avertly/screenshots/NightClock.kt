package de.rimuru.avertly.screenshots

import java.util.SimpleTimeZone
import java.util.TimeZone

/**
 * Sets the default time zone so that [epochSeconds] reads 3:12 at night: the same times on every
 * screenshot, whenever they are recorded.
 */
internal fun setNightClock(epochSeconds: Long) {
    val day = 24 * 60 * 60 * 1000L
    var offset = ((3 * 60 + 12) * 60 * 1000L - epochSeconds * 1000 % day) % day
    if (offset > day / 2) offset -= day
    if (offset <= -day / 2) offset += day
    TimeZone.setDefault(SimpleTimeZone(offset.toInt(), "Screenshots"))
}
