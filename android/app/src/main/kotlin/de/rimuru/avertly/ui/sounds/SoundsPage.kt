package de.rimuru.avertly.ui.sounds

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.domain.alarm.AlarmSound
import de.rimuru.avertly.domain.alarm.BuiltInSound
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle

/** The sounds alarms can choose in HA, to listen to: docs/technical/android-app.md#alarms. */
@Composable
fun SoundsPage(viewModel: SoundsViewModel, onBack: () -> Unit) {
    val own by viewModel.ownSounds.collectAsStateWithLifecycle()
    val playing by viewModel.playing.collectAsStateWithLifecycle()
    // Leaving the page or the app ends the preview
    DisposableEffect(viewModel) { onDispose(viewModel::stop) }
    val row =
        @Composable { sound: AlarmSound, name: String, detail: String? ->
            SoundRow(name, detail, playing == sound, playable = true) {
                if (playing == sound) viewModel.stop() else viewModel.play(sound)
            }
        }
    Page(stringResource(R.string.section_sounds), onBack) {
        SectionTitle(stringResource(R.string.sounds_built_in))
        InfoCard {
            BuiltInSound.entries.forEach { sound ->
                row(
                    AlarmSound.of(sound),
                    stringResource(sound.label),
                    sound.role?.let { stringResource(it) },
                )
            }
        }
        SectionTitle(stringResource(R.string.sounds_own))
        InfoCard {
            if (own.isEmpty()) {
                Text(
                    stringResource(R.string.sounds_own_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            own.forEach { sound ->
                val loaded = viewModel.loaded(sound)
                val alarmSound = AlarmSound.Own(sound.id)
                if (loaded) row(alarmSound, sound.name, null)
                else
                    SoundRow(
                        sound.name,
                        stringResource(R.string.sounds_not_loaded),
                        false,
                        false,
                    ) {}
            }
        }
    }
}

@Composable
private fun SoundRow(
    name: String,
    detail: String?,
    playing: Boolean,
    playable: Boolean,
    onToggle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 4.dp, end = 16.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onToggle, enabled = playable) {
            Icon(
                painterResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play_arrow),
                stringResource(if (playing) R.string.sounds_stop else R.string.sounds_play, name),
            )
        }
    }
}

@get:StringRes
private val BuiltInSound.label
    get() =
        when (this) {
            BuiltInSound.FALLING_TONE -> R.string.sound_falling_tone
            BuiltInSound.GLASS -> R.string.sound_glass
            BuiltInSound.MARIMBA -> R.string.sound_marimba
            BuiltInSound.PHONE_ALARM -> R.string.sound_phone_alarm
            BuiltInSound.PHONE_RINGTONE -> R.string.sound_phone_ringtone
        }

/** Which level plays it by default. */
@get:StringRes
private val BuiltInSound.role
    get() =
        when (this) {
            BuiltInSound.FALLING_TONE -> R.string.sound_role_emergency
            BuiltInSound.GLASS -> R.string.sound_role_alert
            BuiltInSound.MARIMBA -> R.string.sound_role_info
            else -> null
        }
