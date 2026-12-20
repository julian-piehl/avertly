package de.rimuru.avertly.data.protocol

import de.rimuru.avertly.data.crypto.Base64Url
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// HTTP API bodies, written by hand after spec/openapi.yaml and checked against
// spec/fixtures/examples.json.

/**
 * A level from a newer HA that this app does not know rings as an emergency, see [LevelSerializer].
 */
@Serializable(with = LevelSerializer::class)
enum class Level(override val wire: String) : WireValue {
    EMERGENCY("emergency"),
    ALERT("alert"),
    INFO("info"),
}

@Serializable data class ApiError(val error: String, val message: String)

@Serializable
data class InstallationRegistration(
    val name: String,
    @SerialName("app_package") val appPackage: String,
    @SerialName("app_version") val appVersion: String,
    @SerialName("device_model") val deviceModel: String,
    @SerialName("android_version") val androidVersion: String,
    @SerialName("sdk_int") val sdkInt: Int,
)

@Serializable
data class Installation(
    @SerialName("installation_id") val installationId: String,
    val name: String,
    val paired: Boolean,
    @SerialName("user_name") val userName: String? = null,
    @SerialName("companion_device_name") val companionDeviceName: String? = null,
    @SerialName("user_picture") val userPicture: String? = null,
    /** Home Assistant Link, when HA may hand it out. */
    @SerialName("remote_ui_url") val remoteUiUrl: String? = null,
    @SerialName("integration_version") val integrationVersion: String? = null,
    @SerialName("min_app_version") val minAppVersion: String? = null,
    @SerialName("ha_version") val haVersion: String? = null,
)

/**
 * HA's integration version and the oldest app it works with
 * (docs/technical/development/releases.md), and HA's own version for the bug report.
 */
@Serializable
data class Versions(
    @SerialName("integration_version") val integrationVersion: String,
    @SerialName("min_app_version") val minAppVersion: String,
    @SerialName("ha_version") val haVersion: String? = null,
)

@Serializable data class PairingConfirmation(val code: String)

@Serializable
data class SelfTestReport(
    val ts: Long,
    @SerialName("app_version") val appVersion: String,
    @SerialName("android_version") val androidVersion: String,
    @SerialName("sdk_int") val sdkInt: Int,
    val checks: List<SelfTestCheck>,
    /** The silent end-to-end test this report answers; left out otherwise. */
    @SerialName("check_id") val checkId: String? = null,
    /** Seconds from receiving that test to this report; left out if unknown. */
    @SerialName("check_age") val checkAge: Long? = null,
)

@Serializable data class SelfTestCheck(val name: String, val ok: Boolean)

/** HA's side of the bug report: what happened with this installation lately, oldest first. */
@Serializable data class Report(val entries: List<ReportEntry>)

@Serializable data class ReportEntry(val ts: Long, val kind: String, val detail: String)

/** A crash, for the admin's repair issue: the error's type and frames, never its message. */
@Serializable data class CrashReport(val ts: Long, val error: String, val trace: String? = null)

@Serializable
data class InstallationKey(val kid: String, val key: String) {
    /**
     * Built while decoding, so a key that breaks the protocol makes the whole answer unreadable.
     */
    @Transient val decoded = de.rimuru.avertly.data.keys.InstallationKey(kid, Base64Url.decode(key))

    override fun toString() = "InstallationKey(kid=$kid, key=<redacted>)"
}

@Serializable data class KeyState(val kid: String?, val renew: Boolean)

@Serializable data class KeyConfirmation(val kid: String)

@Serializable
data class Alarm(
    @SerialName("alarm_id") val alarmId: String,
    @SerialName("alarm_type") val alarmType: String,
    val level: Level,
    val title: String,
    val text: String? = null,
    val started: Long,
    @SerialName("auto_end_after") val autoEndAfter: Int? = null,
    val icon: String? = null,
    val color: String? = null,
    val sound: String? = null,
    @SerialName("ring_for") val ringFor: Int? = null,
    val ended: Long?,
    @SerialName("can_end") val canEnd: Boolean,
    val acknowledged: Boolean,
    @SerialName("alarm_type_name") val alarmTypeName: String? = null,
    /** Others who acknowledged; this installation's own user is in [acknowledgedOn]. */
    @SerialName("acknowledged_by") val acknowledgedBy: List<String>,
    /** The user's other devices that acknowledged. */
    @SerialName("acknowledged_on") val acknowledgedOn: List<String>,
    /** One of them acknowledged and this device follows that: it stops as if acknowledged here. */
    @SerialName("acknowledged_elsewhere") val acknowledgedElsewhere: Boolean,
    @SerialName("end_reason")
    @Serializable(with = EndReasonSerializer::class)
    val endReason: EndReason? = null,
    @SerialName("ended_by") val endedBy: String? = null,
) {
    /** What the alarm's push carried. */
    val content: AlarmContent
        get() =
            AlarmContent(
                alarmId,
                alarmType,
                level,
                title,
                text,
                started,
                autoEndAfter,
                icon,
                color,
                sound,
                ringFor,
            )
}

/** How an alarm ended; one from a newer HA that this app does not know reads as unknown (null). */
enum class EndReason(override val wire: String) : WireValue {
    APP("app"),
    ACTION("action"),
    SIREN("siren"),
    AUTO_END("auto_end"),
    ACKNOWLEDGED("acknowledged"),
}

@Serializable data class AlarmList(val alarms: List<Alarm>)

@Serializable
enum class AlarmStatus {
    @SerialName("delivered") DELIVERED,
    @SerialName("displayed") DISPLAYED,
    @SerialName("acknowledged") ACKNOWLEDGED,
}

@Serializable
data class StatusReport(
    @SerialName("installation_id") val installationId: String,
    val status: AlarmStatus,
    val ts: Long,
)

@Serializable data class EndRequest(@SerialName("installation_id") val installationId: String)

@Serializable
data class TestAlarmRequest(val title: String, val text: String? = null, val delay: Int = 0)

@Serializable data class TestAlarmSent(@SerialName("alarm_id") val alarmId: String)

@Serializable data class SoundList(val sounds: List<Sound>)

/**
 * An own sound in HA; the app loads its file in advance and checks it against [size] and [sha256].
 */
@Serializable data class Sound(val id: String, val name: String, val size: Long, val sha256: String)
