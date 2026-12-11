package de.rimuru.avertly.data.sounds

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.domain.alarm.AlarmSound
import javax.inject.Inject
import javax.inject.Singleton

/** Where a sound's file is, for the alarm service and the Sounds page alike. */
@Singleton
class SoundUris
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val store: SoundStore,
) {
    /** Null for an own sound not loaded, or a phone sound the user removed. */
    fun of(sound: AlarmSound): Uri? =
        when (sound) {
            is AlarmSound.Bundled -> AlarmNotifications.rawSound(context, sound.resource)
            AlarmSound.PhoneAlarm ->
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
            AlarmSound.PhoneRingtone ->
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            is AlarmSound.Own -> store.file(sound.id)?.toUri()
        }
}
