package de.rimuru.avertly.data.sounds

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import de.rimuru.avertly.data.report.AppLog

/**
 * Plays sounds the same way for alarms and previews, so a preview sounds like the alarm.
 *
 * MediaPlayer's own looping restarts the decoder at the end of every pass, which leaves an audible
 * gap. A looping sound therefore always has the next pass prepared in a second player, which
 * Android starts without a gap (setNextMediaPlayer).
 */
class SoundPlayer
private constructor(
    private val context: Context,
    private val uri: Uri,
    private val usage: Int,
    private val loop: Boolean,
    private val wakeLock: Boolean,
    private val device: AudioDeviceInfo?,
    private val volume: Float,
    private val onDone: () -> Unit,
    private val onError: () -> Unit,
) {
    private var current: MediaPlayer? = null
    private var next: MediaPlayer? = null
    private var startedAt = 0L

    /**
     * How far the current pass is, 0 to 1; null if unknown, e.g. for a stream. Counted from the
     * start: a player started by setNextMediaPlayer reports its position late, while passes follow
     * each other without a gap, so each lasts exactly the sound's length.
     */
    val progress: Float?
        get() {
            val duration = current?.duration?.takeIf { it > 0 } ?: return null
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            return if (loop) (elapsed % duration).toFloat() / duration
            else (elapsed.toFloat() / duration).coerceAtMost(1f)
        }

    fun release() {
        current?.release()
        next?.release()
        current = null
        next = null
    }

    private fun prepared(): MediaPlayer {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(context, uri)
            // Android 9+; below, the sound takes Android's own route
            if (device != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                player.setPreferredDevice(device)
            }
            player.setVolume(volume, volume)
            if (wakeLock) player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            player.setOnCompletionListener(::passEnded)
            player.setOnErrorListener { _, what, extra ->
                AppLog.w(TAG, "Sound failed ($what, $extra)")
                release()
                onError()
                true
            }
            player.prepare()
        } catch (e: Exception) {
            player.release()
            throw e
        }
        return player
    }

    private fun passEnded(player: MediaPlayer) {
        if (player !== current) return
        if (!loop) {
            onDone()
            return
        }
        val following = next
        if (following == null) {
            // The next pass could not be prepared: repeat this one, with MediaPlayer's gap
            player.start()
            return
        }
        // Android already started the next pass; prepare the one after it
        player.release()
        current = following
        next = runCatching { prepared() }.getOrNull()?.also { following.setNextMediaPlayer(it) }
    }

    companion object {
        private const val TAG = "SoundPlayer"

        /**
         * Starts [uri] on [usage], in a loop or once, after which [onDone] runs. [onError] runs if
         * it fails while playing. Null if it cannot be played at all, e.g. a deleted ringtone.
         * [device] routes it there instead of Android's choice; [volume] scales the stream volume.
         */
        fun start(
            context: Context,
            uri: Uri,
            usage: Int,
            loop: Boolean,
            wakeLock: Boolean = false,
            device: AudioDeviceInfo? = null,
            volume: Float = 1f,
            onDone: () -> Unit = {},
            onError: () -> Unit = {},
        ): SoundPlayer? {
            val sound =
                SoundPlayer(context, uri, usage, loop, wakeLock, device, volume, onDone, onError)
            return try {
                val first = sound.prepared()
                sound.current = first
                if (loop) {
                    sound.next = sound.prepared().also { first.setNextMediaPlayer(it) }
                }
                first.start()
                sound.startedAt = SystemClock.elapsedRealtime()
                sound
            } catch (e: Exception) {
                // IOException, IllegalStateException, SecurityException and others from the source
                AppLog.w(TAG, "Sound not playable: ${e.javaClass.simpleName}")
                sound.release()
                null
            }
        }
    }
}
