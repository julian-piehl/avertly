package de.rimuru.avertly.ui.sounds

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.domain.alarm.AlarmSound
import de.rimuru.avertly.domain.alarm.BuiltInSound
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle

/**
 * The sounds alarms can choose in HA, to listen to:
 * docs/technical/system/sounds.md#the-sounds-page.
 */
@Composable
fun SoundsPage(viewModel: SoundsViewModel, onBack: () -> Unit) {
    val own by viewModel.ownSounds.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val playing by viewModel.playing.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    // Leaving the page or the app ends the preview
    DisposableEffect(viewModel) { onDispose(viewModel::stop) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stop() }
    val row =
        @Composable { sound: AlarmSound, name: String, detail: String? ->
            SoundRow(name, detail, if (playing == sound) viewModel::progress else null) {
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
                if (sound.id in loaded) row(AlarmSound.Own(sound.id), sound.name, null)
                else
                    SoundRow(
                        sound.name,
                        stringResource(R.string.sounds_not_loaded),
                        null,
                        onToggle = null,
                    )
            }
            Text(
                stringResource(R.string.sounds_own_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val working = loading == SoundsViewModel.Loading.WORKING
            OutlinedButton(
                onClick = viewModel::load,
                enabled = !working,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (working) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.sounds_load))
            }
            if (loading == SoundsViewModel.Loading.FAILED) {
                Text(
                    stringResource(R.string.sounds_load_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * A sound with its play button, disabled without [onToggle]. While it plays, [progress] fills a
 * ring around the button.
 */
@Composable
private fun SoundRow(
    name: String,
    detail: String?,
    progress: (() -> Float?)?,
    onToggle: (() -> Unit)?,
) {
    val playing = progress != null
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
        Box(contentAlignment = Alignment.Center) {
            if (progress != null) PassProgress(progress)
            IconButton(onClick = { onToggle?.invoke() }, enabled = onToggle != null) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_stop else R.drawable.ic_play_arrow),
                    stringResource(
                        if (playing) R.string.sounds_stop else R.string.sounds_play,
                        name,
                    ),
                )
            }
        }
    }
}

/** How far the current pass of a looping sound is, read every frame; starts over with each pass. */
@Composable
private fun PassProgress(progress: () -> Float?) {
    var value by remember { mutableStateOf(progress()) }
    LaunchedEffect(progress) {
        while (true) withFrameMillis { value = progress() }
    }
    val modifier = Modifier.size(40.dp)
    // A sound of unknown length still shows that it plays
    value?.let { CircularProgressIndicator({ it }, modifier, strokeWidth = 3.dp) }
        ?: CircularProgressIndicator(modifier, strokeWidth = 3.dp)
}

@get:StringRes
private val BuiltInSound.label
    get() =
        when (this) {
            BuiltInSound.FALLING_TONE -> R.string.sound_falling_tone
            BuiltInSound.GLASS -> R.string.sound_glass
            BuiltInSound.MARIMBA -> R.string.sound_marimba
            BuiltInSound.DEVICE_ALARM -> R.string.sound_device_alarm
            BuiltInSound.DEVICE_RINGTONE -> R.string.sound_device_ringtone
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
