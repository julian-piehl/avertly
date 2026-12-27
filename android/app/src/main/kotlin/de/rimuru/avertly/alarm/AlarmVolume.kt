package de.rimuru.avertly.alarm

import android.content.Context
import android.media.AudioManager
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The alarm stream at full volume while an emergency rings, and the user's own volume afterwards.
 * The own volume is kept on disk: if the process dies while it rings, the user's alarm clock would
 * otherwise stay at full volume.
 */
@Singleton
class AlarmVolume @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val prefs
        get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val audio
        get() = context.getSystemService(AudioManager::class.java)

    /** Full volume, the user's own remembered first. */
    fun raise() {
        if (!prefs.contains(OWN)) {
            prefs.edit(commit = true) { putInt(OWN, audio.getStreamVolume(STREAM)) }
        }
        set(audio.getStreamMaxVolume(STREAM))
    }

    /** Back to the user's own volume, if an alarm raised it. */
    fun restore() {
        if (!prefs.contains(OWN)) return
        set(prefs.getInt(OWN, 0))
        prefs.edit(commit = true) { remove(OWN) }
    }

    private fun set(volume: Int) {
        try {
            audio.setStreamVolume(STREAM, volume, 0)
        } catch (_: SecurityException) {
            // Some Do Not Disturb modes refuse volume changes; the alarm still plays at the current
            // volume
        }
    }

    private companion object {
        const val PREFS = "alarm_volume"
        const val OWN = "own"
        const val STREAM = AudioManager.STREAM_ALARM
    }
}
