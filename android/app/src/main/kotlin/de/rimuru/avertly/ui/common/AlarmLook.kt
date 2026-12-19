package de.rimuru.avertly.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import io.github.timoptr.mdiicons.Mdi
import io.github.timoptr.mdiicons.MdiIcon
import io.github.timoptr.mdiicons.rememberImageVector

/*
 * An alarm's look: its own icon and color from HA, else its level's. Only the look; the level alone
 * decides sound and full screen. See docs/technical/architecture.md#alarm-look.
 */

private const val MDI_PREFIX = "mdi:"

/**
 * One mode's colors: the alarm screen, the slider on it, and the mark in lists and notifications.
 */
data class AlarmColors(
    val container: Color,
    val onContainer: Color,
    val accent: Color,
    val onAccent: Color,
    val mark: Color,
)

data class AlarmPalette(val light: AlarmColors, val dark: AlarmColors)

/** The alarm's own icon, or null for the level's: only `mdi:` names the catalog knows. */
fun alarmIcon(name: String?): MdiIcon? =
    name?.takeIf { it.startsWith(MDI_PREFIX) }?.removePrefix(MDI_PREFIX)?.let(Mdi::fromMdiName)

/** The colors of an HA color name, or null for one this version does not know or leaves out. */
fun alarmPalette(name: String?): AlarmPalette? = name?.let(ALARM_COLORS::get)

/** The HA color a level shows when the alarm has none of its own, or one the app does not know. */
fun levelColorName(level: Level) =
    when (level) {
        Level.EMERGENCY -> "red"
        Level.ALERT -> "deep-orange"
        Level.INFO -> "blue"
    }

/** The alarm's own colors, else its level's: every alarm looks the same wherever it shows. */
fun alarmPalette(alarm: AlarmContent): AlarmPalette =
    alarmPalette(alarm.color) ?: ALARM_COLORS.getValue(levelColorName(alarm.level))

/** [alarmPalette] in the current mode. */
@Composable
fun alarmColors(alarm: AlarmContent): AlarmColors =
    alarmPalette(alarm).let { if (isSystemInDarkTheme()) it.dark else it.light }

@DrawableRes
fun levelIcon(level: Level) =
    when (level) {
        Level.EMERGENCY -> R.drawable.ic_error
        Level.ALERT -> R.drawable.ic_notifications_active
        Level.INFO -> R.drawable.ic_info
    }

/** The alarm's icon in its mark color, as in the history. */
@Composable
fun AlarmMark(alarm: AlarmContent, modifier: Modifier = Modifier) {
    val tint = alarmColors(alarm).mark
    val icon = alarmIcon(alarm.icon)
    if (icon != null) Icon(icon.rememberImageVector(), null, modifier, tint = tint)
    else Icon(painterResource(levelIcon(alarm.level)), null, modifier, tint = tint)
}
