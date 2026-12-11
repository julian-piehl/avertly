package de.rimuru.avertly.ui.sounds

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.protocol.Sound
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.data.sounds.SoundUris
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.domain.alarm.AlarmSound
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Every sound an alarm can play, to listen to one at a time. */
@HiltViewModel
class SoundsViewModel
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val store: SoundStore,
    private val uris: SoundUris,
    soundWork: SoundWork,
) : ViewModel() {
    private var player: MediaPlayer? = null
    private val _playing = MutableStateFlow<AlarmSound?>(null)

    val ownSounds: StateFlow<List<Sound>> = store.sounds

    /** The sound playing right now, if any. */
    val playing: StateFlow<AlarmSound?> = _playing.asStateFlow()

    init {
        // What the page shows should be current, e.g. a sound added in HA a moment ago
        soundWork.sync()
    }

    fun loaded(sound: Sound) = store.loaded(sound.id)

    /** Plays [sound] once, stopping whatever played before; false if it cannot be played. */
    fun play(sound: AlarmSound): Boolean {
        stop()
        val uri = uris.of(sound) ?: return false
        val started =
            MediaPlayer().apply {
                // Media volume, so the volume buttons set it on this page; an alarm is louder
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
                )
                setOnCompletionListener { stop() }
            }
        try {
            started.setDataSource(context, uri)
            started.prepare()
            started.start()
        } catch (_: Exception) {
            // Unreadable or gone, e.g. a ringtone the user deleted
            started.release()
            return false
        }
        player = started
        _playing.value = sound
        return true
    }

    fun stop() {
        player?.release()
        player = null
        _playing.value = null
    }

    override fun onCleared() = stop()
}
