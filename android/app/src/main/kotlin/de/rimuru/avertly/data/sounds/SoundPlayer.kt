package de.rimuru.avertly.data.sounds

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log

/** Starts sounds the same way for alarms and previews, so a preview sounds like the alarm. */
object SoundPlayer {
    private const val TAG = "SoundPlayer"

    /**
     * Plays [uri] on [usage], looping if [loop]; [setUp] adds listeners before it starts. Null if
     * the sound cannot be played, e.g. a deleted ringtone.
     */
    fun start(
        context: Context,
        uri: Uri,
        usage: Int,
        loop: Boolean,
        setUp: MediaPlayer.() -> Unit = {},
    ): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = loop
                setUp()
                prepare()
                start()
            }
        } catch (e: Exception) {
            // IOException, IllegalStateException, SecurityException and others from the source
            Log.w(TAG, "Sound not playable: ${e.javaClass.simpleName}")
            player.release()
            null
        }
    }
}
