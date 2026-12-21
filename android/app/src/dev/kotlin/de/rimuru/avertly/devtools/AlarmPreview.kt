package de.rimuru.avertly.devtools

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.ui.alarm.AlarmScreen
import de.rimuru.avertly.ui.alarm.AlarmViewModel
import de.rimuru.avertly.ui.theme.DarkColors

/** Made-up alarms the preview shows; [color] null keeps each level's own. */
enum class AlarmPreset(@param:StringRes val title: Int, @param:StringRes val detail: Int) {
    EMERGENCY(R.string.preview_emergency, R.string.preview_emergency_detail),
    ALERT(R.string.preview_alert, R.string.preview_alert_detail),
    TWO(R.string.preview_two, R.string.preview_two_detail),
    LONG_TEXT(R.string.preview_long_text, R.string.preview_long_text_detail),
    ACKNOWLEDGED(R.string.preview_acknowledged, R.string.preview_acknowledged_detail);

    fun alarms(color: String?, now: Long): List<AlarmEntry> {
        fun alarm(
            id: String,
            level: Level,
            title: String,
            text: String,
            icon: String,
            type: String,
            acknowledged: Boolean = false,
        ): AlarmEntry {
            val started = now - 150
            val content =
                AlarmContent(id, "preview", level, title, text, started, icon = icon, color = color)
            val details =
                Alarm(
                    id,
                    "preview",
                    level,
                    title,
                    started = started,
                    ended = null,
                    canEnd = true,
                    acknowledged = acknowledged,
                    alarmTypeName = type,
                    acknowledgedBy = if (acknowledged) listOf("Anna") else emptyList(),
                    acknowledgedOn = emptyList(),
                    acknowledgedElsewhere = false,
                )
            return AlarmEntry(
                content,
                receivedAt = started,
                acknowledgedAt = if (acknowledged) now - 20 else null,
                details = details,
            )
        }
        val smoke =
            alarm(
                "smoke",
                Level.EMERGENCY,
                "Smoke in the kitchen",
                "Kitchen smoke detector",
                "mdi:fire",
                "Fire",
            )
        return when (this) {
            EMERGENCY -> listOf(smoke)
            ALERT ->
                listOf(
                    alarm(
                        "door",
                        Level.ALERT,
                        "Back door opened",
                        "Nobody is home",
                        "mdi:shield-alert",
                        "Burglary",
                    )
                )
            TWO ->
                listOf(
                    smoke,
                    alarm(
                        "water",
                        Level.EMERGENCY,
                        "Water in the basement",
                        "Water sensor basement",
                        "mdi:water-alert",
                        "Leak",
                    ),
                )
            LONG_TEXT ->
                listOf(
                    alarm(
                        "leak",
                        Level.EMERGENCY,
                        "Water under the boiler in the basement",
                        LONG_TEXT_EXAMPLE,
                        "mdi:water-alert",
                        "Leak",
                    )
                )
            ACKNOWLEDGED ->
                listOf(
                    alarm(
                        "smoke",
                        Level.EMERGENCY,
                        "Smoke in the kitchen",
                        "Kitchen smoke detector",
                        "mdi:fire",
                        "Fire",
                        acknowledged = true,
                    )
                )
        }
    }
}

private const val LONG_TEXT_EXAMPLE =
    "The leak sensor under the boiler reports water. Turn off the main water valve next to the " +
        "washing machine: the red lever, turned across the pipe. Then switch off the fuse for the " +
        "basement, number 7, before you step into the water. The spare key is in the garden shed, " +
        "under the flower pot left of the door. Call the plumber on the number on the fridge."

/**
 * The real alarm screen with made-up alarms, without ringing, notifications or reports to HA: to
 * look at it as in the app, without the band and stripes. Acknowledging and ending act on the
 * preview's alarms only; like the real screen, it closes once nothing is left to show. Not the real
 * alarm screen's window: it neither shows above the lock screen nor guards against pockets.
 */
class AlarmPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Light icons in the system bars: the alarm screen is dark in light mode too
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val preset = AlarmPreset.valueOf(intent.getStringExtra(EXTRA_PRESET)!!)
        val color = intent.getStringExtra(EXTRA_COLOR)
        val now = System.currentTimeMillis() / 1000
        // The acknowledged preset opens it for review, as a tap on its notification would
        val review = if (preset == AlarmPreset.ACKNOWLEDGED) "smoke" else null
        setContent {
            MaterialTheme(DarkColors) {
                // Starts anew when the activity is recreated, e.g. when the device is turned
                var alarms by remember { mutableStateOf(preset.alarms(color, now)) }
                val pages = AlarmViewModel.pages(alarms, review)
                LaunchedEffect(pages.isEmpty()) { if (pages.isEmpty()) finish() }
                if (pages.isEmpty()) return@MaterialTheme
                AlarmScreen(
                    pages = pages,
                    request = null,
                    onDisplayed = {},
                    onAcknowledge = { id ->
                        val at = System.currentTimeMillis() / 1000
                        alarms = alarms.map {
                            when {
                                it.alarmId == id -> it.copy(acknowledgedAt = at)
                                it.acknowledged -> it
                                else -> it.copy(silenced = true)
                            }
                        }
                    },
                    onEnd = { id -> alarms = alarms.filterNot { it.alarmId == id } },
                    onClose = ::finish,
                )
            }
        }
    }

    companion object {
        private const val EXTRA_PRESET = "preset"
        private const val EXTRA_COLOR = "color"

        fun start(context: Context, preset: AlarmPreset, color: String?) =
            context.startActivity(
                Intent(context, AlarmPreviewActivity::class.java)
                    .putExtra(EXTRA_PRESET, preset.name)
                    .putExtra(EXTRA_COLOR, color)
            )
    }
}
