package de.rimuru.avertly.ui.alarms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import kotlinx.coroutines.delay

/** How long an alarm has been running since [since] (Unix seconds), updated every second. */
@Composable
fun runningFor(since: Long): String {
    val now by
        produceState(System.currentTimeMillis() / 1000) {
            while (true) {
                value = System.currentTimeMillis() / 1000
                delay(1000 - System.currentTimeMillis() % 1000)
            }
        }
    val seconds = (now - since).coerceAtLeast(0)
    return when {
        seconds < 60 -> stringResource(R.string.duration_seconds, seconds)
        seconds < 3600 -> stringResource(R.string.duration_minutes, seconds / 60)
        else -> stringResource(R.string.duration_hours, seconds / 3600, seconds % 3600 / 60)
    }
}
