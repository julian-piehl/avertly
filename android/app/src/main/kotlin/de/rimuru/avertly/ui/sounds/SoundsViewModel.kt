package de.rimuru.avertly.ui.sounds

import android.content.Context
import android.media.AudioAttributes
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.protocol.Sound
import de.rimuru.avertly.data.sounds.SoundPlayer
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
    private var player: SoundPlayer? = null
    private val _playing = MutableStateFlow<AlarmSound?>(null)

    val ownSounds: StateFlow<List<Sound>> = store.sounds

    /** IDs of the own sounds that are loaded and can be played. */
    val loaded: StateFlow<Set<String>> = store.loaded

    /** The sound playing right now, if any. */
    val playing: StateFlow<AlarmSound?> = _playing.asStateFlow()

    init {
        // What the page shows should be current, e.g. a sound added in HA a moment ago
        soundWork.sync()
    }

    /**
     * Plays [sound] in a loop, as an alarm rings, until stopped; stops whatever played before.
     * False if it cannot be played.
     */
    fun play(sound: AlarmSound): Boolean {
        stop()
        val uri = uris.of(sound) ?: return false
        // Media volume, so the volume buttons set it on this page; an alarm uses its own stream
        val started =
            SoundPlayer.start(
                context,
                uri,
                AudioAttributes.USAGE_MEDIA,
                loop = true,
                onError = ::stop,
            ) ?: return false
        player = started
        _playing.value = sound
        return true
    }

    /** How far the current pass is, 0 to 1; null if unknown, e.g. for a stream. */
    fun progress(): Float? = player?.progress

    fun stop() {
        player?.release()
        player = null
        _playing.value = null
    }

    override fun onCleared() = stop()
}
