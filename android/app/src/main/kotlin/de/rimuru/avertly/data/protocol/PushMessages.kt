package de.rimuru.avertly.data.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Push messages, written by hand after spec/openapi.yaml and checked against spec/fixtures/.

/** Intent extras of a broadcast. */
@Serializable data class PushEnvelope(val v: String, val kid: String, val p: String)

/** Decrypted payload; the JSON `type` selects the subclass. */
@Serializable
sealed interface PushMessage {
    val id: String
    val ts: Long

    @Serializable
    @SerialName("alarm")
    data class Alarm(override val id: String, override val ts: Long, val data: AlarmContent) :
        PushMessage

    @Serializable
    @SerialName("ended")
    data class Ended(override val id: String, override val ts: Long, val data: EndedData) :
        PushMessage

    @Serializable
    @SerialName("acknowledged")
    data class Acknowledged(
        override val id: String,
        override val ts: Long,
        val data: AcknowledgedData,
    ) : PushMessage

    @Serializable
    @SerialName("key_rotation")
    data class KeyRotation(
        override val id: String,
        override val ts: Long,
        val data: KeyRotationData,
    ) : PushMessage

    @Serializable
    @SerialName("sounds_changed")
    data class SoundsChanged(
        override val id: String,
        override val ts: Long,
        val data: SoundsChangedData,
    ) : PushMessage

    @Serializable
    @SerialName("check")
    data class Check(override val id: String, override val ts: Long, val data: CheckData) :
        PushMessage

    @Serializable
    @SerialName("pairing")
    data class Pairing(override val id: String, override val ts: Long, val data: PairingData) :
        PushMessage
}

@Serializable
data class AlarmContent(
    @SerialName("alarm_id") val alarmId: String,
    @SerialName("alarm_type") val alarmType: String,
    val level: Level,
    val title: String,
    val text: String? = null,
    val started: Long,
    @SerialName("auto_end_after") val autoEndAfter: Int? = null,
    /** `mdi:` icon; null, or unknown to the app, for the level's. */
    val icon: String? = null,
    /**
     * HA theme color name, kept as text so a newer color falls back instead of failing the alarm.
     */
    val color: String? = null,
    /**
     * Built-in sound name or `own:<id>`, kept as text so an unknown one plays the level's sound;
     * null for the level's. Only for `emergency` and `alert`.
     */
    val sound: String? = null,
    /** Seconds it rings, `0` for once through; null for the level's maximum, which also caps it. */
    @SerialName("ring_for") val ringFor: Int? = null,
)

@Serializable data class EndedData(@SerialName("alarm_id") val alarmId: String)

@Serializable
data class AcknowledgedData(@SerialName("alarm_id") val alarmId: String, val device: String)

/** Carries nothing: HA only asks for a new key. */
@Serializable data object KeyRotationData

/** Carries nothing: the app gets the list of own sounds through the API. */
@Serializable data object SoundsChangedData

@Serializable data class CheckData(@SerialName("check_id") val checkId: String)

@Serializable
data class PairingData(val code: String) {
    override fun toString() = "PairingData(code=<redacted>)"
}
