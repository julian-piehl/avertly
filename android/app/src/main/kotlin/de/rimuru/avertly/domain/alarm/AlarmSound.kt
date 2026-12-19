package de.rimuru.avertly.domain.alarm

import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level

/** Sounds every app has, as HA names them (spec/openapi.yaml, BuiltInSound); never renamed. */
enum class BuiltInSound(val key: String) {
    FALLING_TONE("falling_tone"),
    GLASS("glass"),
    MARIMBA("marimba"),
    DEVICE_ALARM("device_alarm"),
    DEVICE_RINGTONE("device_ringtone"),
}

/** What plays for an alarm; see docs/technical/architecture.md#alarm-sounds. */
sealed interface AlarmSound {
    /** One of the app's own sounds, the raw resource `sound_<key>`. */
    data class Bundled(val sound: BuiltInSound) : AlarmSound {
        val resource: String
            get() = "sound_${sound.key}"
    }

    data object DeviceAlarm : AlarmSound

    data object DeviceRingtone : AlarmSound

    /** Uploaded in HA and loaded in advance. */
    data class Own(val id: String) : AlarmSound

    companion object {
        const val OWN_PREFIX = "own:"
        /** The integration's random IDs, so an ID can never name another file. */
        val OWN_ID = Regex("^[A-Za-z0-9_-]{22}$")

        /** The level's own sound: unmistakable for emergency, calmer for alert. */
        fun default(level: Level): Bundled =
            Bundled(if (level == Level.EMERGENCY) BuiltInSound.FALLING_TONE else BuiltInSound.GLASS)

        /** The alarm's choice; an unknown or malformed one plays the level's sound. */
        fun of(content: AlarmContent): AlarmSound {
            val name = content.sound ?: return default(content.level)
            if (name.startsWith(OWN_PREFIX)) {
                val id = name.removePrefix(OWN_PREFIX)
                return if (OWN_ID.matches(id)) Own(id) else default(content.level)
            }
            return of(BuiltInSound.entries.find { it.key == name } ?: return default(content.level))
        }

        fun of(sound: BuiltInSound): AlarmSound =
            when (sound) {
                BuiltInSound.DEVICE_ALARM -> DeviceAlarm
                BuiltInSound.DEVICE_RINGTONE -> DeviceRingtone
                else -> Bundled(sound)
            }
    }
}
