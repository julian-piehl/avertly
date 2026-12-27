package de.rimuru.avertly.testing

import android.content.Context
import android.content.Intent
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.api.HaConfig
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.crypto.EnvelopeCrypto
import de.rimuru.avertly.data.installation.ThisDevice
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.AlarmList
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.protocol.CheckData
import de.rimuru.avertly.data.protocol.CrashReport
import de.rimuru.avertly.data.protocol.EndReason
import de.rimuru.avertly.data.protocol.EndRequest
import de.rimuru.avertly.data.protocol.Installation
import de.rimuru.avertly.data.protocol.InstallationKey
import de.rimuru.avertly.data.protocol.InstallationRegistration
import de.rimuru.avertly.data.protocol.KeyConfirmation
import de.rimuru.avertly.data.protocol.KeyRotationData
import de.rimuru.avertly.data.protocol.KeyState
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.protocol.PairingConfirmation
import de.rimuru.avertly.data.protocol.PairingData
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.PushMessage
import de.rimuru.avertly.data.protocol.Report
import de.rimuru.avertly.data.protocol.ReportEntry
import de.rimuru.avertly.data.protocol.SelfTestReport
import de.rimuru.avertly.data.protocol.Sound
import de.rimuru.avertly.data.protocol.SoundList
import de.rimuru.avertly.data.protocol.SoundsChangedData
import de.rimuru.avertly.data.protocol.StatusReport
import de.rimuru.avertly.data.protocol.TestAlarmRequest
import de.rimuru.avertly.data.protocol.TestAlarmSent
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.domain.push.Clock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import retrofit2.HttpException
import retrofit2.Response

/**
 * The integration as the app sees it: its API in memory, and the pushes it sends through the
 * Companion app. Tests change what HA knows and check what the app told it. Shared by the JVM tests
 * and the device tests; its time is the app's [Clock].
 */
@Singleton
class FakeHa @Inject constructor(private val clock: Clock) : AvertlyApi {
    /** Off: every call fails like a lost connection. */
    var reachable = true

    val installationId = "installation1".padEnd(22, 'A')
    var paired = true
    /** Home Assistant Link as the integration reports it with the installation. */
    var remoteUiUrl: String? = null
    /** The user's picture: its path in the installation's answer, and its bytes there. */
    var userPicture: String? = null
    var pictureBytes = ByteArray(0)
    val downloads = mutableListOf<String>()

    /** The code of the last pairing request; confirming takes only this one, once. */
    var pairingCode: String? = null
        private set

    /** Off: HA removed the installation, e.g. its device was deleted. */
    var knowsInstallation = true
    /** The key pushes use; the setup's first handout confirms it again. */
    var currentKey = keyNamed("key1")
    var pendingKey: InstallationKey? = null

    /** HA asks for a new key, as after the renew button. */
    var renew = false

    /** The confirmation is lost on the way, as when the device switches networks. */
    var confirmationLost = false

    /** HA takes the confirmation, but its answer is lost on the way back. */
    var confirmationAnswerLost = false

    /** Alarms HA keeps for this device, by ID. */
    val alarms = mutableMapOf<String, Alarm>()

    /** What the app reported, in order. */
    val reports = mutableListOf<Pair<String, AlarmStatus>>()
    val endRequests = mutableListOf<String>()
    val selfTests = mutableListOf<SelfTestReport>()
    val crashes = mutableListOf<CrashReport>()
    /** HA's history of the installation, for the bug report. */
    var history = listOf<ReportEntry>()
    val confirmedKeys = mutableListOf<String>()
    var keyRequests = 0

    /** Keys handed out so far; the n-th is named `key<n>`. */
    var keyHandouts = 0
    var activeAlarmRequests = 0

    private var counter = 0

    fun id(prefix: String) = "$prefix${counter++}".padEnd(22, 'A')

    /** Starts an alarm in HA and returns the push it sends, [late] seconds after its start. */
    fun alarm(
        title: String = "Fire in the kitchen",
        level: Level = Level.EMERGENCY,
        late: Long = 0,
        canEnd: Boolean = true,
        sound: String? = null,
        ringFor: Int? = null,
    ): PushMessage.Alarm {
        val started = clock.now() - late
        val content =
            AlarmContent(
                id("alarm"),
                "fire",
                level,
                title,
                started = started,
                sound = sound,
                ringFor = ringFor,
            )
        alarms[content.alarmId] =
            Alarm(
                content.alarmId,
                content.alarmType,
                level,
                title,
                started = started,
                sound = sound,
                ringFor = ringFor,
                ended = null,
                canEnd = canEnd,
                acknowledged = false,
                alarmTypeName = "Fire",
                acknowledgedBy = emptyList(),
                acknowledgedOn = emptyList(),
                acknowledgedElsewhere = false,
            )
        return PushMessage.Alarm(id("message"), started, content)
    }

    /** The pairing push with the code HA sent for the last pairing request. */
    fun pairing() =
        PushMessage.Pairing(id("message"), clock.now(), PairingData(checkNotNull(pairingCode)))

    /** Asks for a new key like the button in HA; returns the push that announces it. */
    fun renewKey(): PushMessage.KeyRotation {
        renew = true
        return PushMessage.KeyRotation(id("message"), clock.now(), KeyRotationData)
    }

    /** Ends an alarm in HA, like a person or automation would. */
    fun end(alarmId: String, reason: EndReason = EndReason.ACTION, by: String? = "Kitchen") {
        alarms[alarmId] =
            alarms.getValue(alarmId).copy(ended = clock.now(), endReason = reason, endedBy = by)
    }

    /** The broadcast the Companion app delivers for [message], encrypted with the current key. */
    fun push(context: Context, message: PushMessage, with: InstallationKey = currentKey): Intent {
        val plaintext =
            ProtocolJson.encodeToString(PushMessage.serializer(), message).encodeToByteArray()
        return Intent("de.rimuru.avertly.action.PUSH")
            .setPackage(context.packageName)
            .putExtra("v", "1")
            .putExtra("kid", with.kid)
            .putExtra("p", EnvelopeCrypto.encrypt(with.kid, Base64Url.decode(with.key), plaintext))
    }

    private fun online() {
        if (!reachable) throw IOException("unreachable")
    }

    private fun refuse(code: Int, error: String? = null): Nothing {
        val body = error?.let { """{"error":"$it","message":"Refused by the fake HA."}""" } ?: "{}"
        throw HttpException(Response.error<Unit>(code, body.toResponseBody()))
    }

    private fun known(alarmId: String) = alarms[alarmId] ?: refuse(404)

    override suspend fun register(body: InstallationRegistration): Installation {
        online()
        return installation(installationId)
    }

    override suspend fun installation(id: String): Installation {
        online()
        if (id != installationId || !knowsInstallation) refuse(404)
        return Installation(
            installationId,
            "Pixel 9",
            paired,
            remoteUiUrl = remoteUiUrl,
            userPicture = userPicture,
            integrationVersion = versions.integrationVersion,
            minAppVersion = versions.minAppVersion,
            haVersion = versions.haVersion,
        )
    }

    override suspend fun deleteInstallation(id: String) {
        online()
        if (id != installationId || !knowsInstallation) refuse(404)
        knowsInstallation = false
    }

    override suspend fun keyState(id: String): KeyState {
        online()
        keyRequests++
        return KeyState(currentKey.kid, renew)
    }

    override suspend fun newKey(id: String): InstallationKey {
        online()
        return keyNamed("key${++keyHandouts}").also { pendingKey = it }
    }

    override suspend fun confirmKey(id: String, body: KeyConfirmation) {
        online()
        if (confirmationLost) throw IOException("lost")
        val pending = pendingKey
        when (body.kid) {
            currentKey.kid -> Unit
            pending?.kid -> {
                currentKey = pending
                pendingKey = null
                renew = false
            }
            else -> refuse(400)
        }
        confirmedKeys += body.kid
        if (confirmationAnswerLost) throw IOException("lost")
    }

    override suspend fun requestPairing(id: String) {
        online()
        pairingCode = id("code")
    }

    override suspend fun confirmPairing(id: String, body: PairingConfirmation): Installation {
        online()
        // Codes are single-use, as in the integration
        if (body.code != pairingCode) refuse(400, "invalid_code")
        pairingCode = null
        paired = true
        return installation(id)
    }

    override suspend fun alarms(installationId: String, active: Boolean): AlarmList {
        online()
        if (active) activeAlarmRequests++
        return AlarmList(alarms.values.filter { !active || it.ended == null })
    }

    override suspend fun alarm(id: String, installationId: String): Alarm {
        online()
        return known(id)
    }

    override suspend fun reportStatus(id: String, body: StatusReport) {
        online()
        known(id)
        reports += id to body.status
    }

    override suspend fun end(id: String, body: EndRequest) {
        online()
        if (!known(id).canEnd) refuse(403)
        endRequests += id
        end(id, EndReason.APP, by = null)
    }

    override suspend fun testAlarm(id: String, body: TestAlarmRequest): TestAlarmSent {
        online()
        return TestAlarmSent(alarm(body.title).data.alarmId)
    }

    override suspend fun reportSelfTest(id: String, body: SelfTestReport): Versions {
        online()
        selfTests += body
        return versions
    }

    /** What HA answers about its version; the app's own by default. */
    var versions = Versions(ThisDevice.appVersion, ThisDevice.appVersion)

    /** Own sounds as HA lists them, with the files it serves. */
    val sounds = mutableMapOf<String, Pair<Sound, ByteArray>>()

    /** Downloads of own sounds, by ID. */
    val soundDownloads = mutableListOf<String>()

    /** Bytes of own sounds the app read, so a test sees where it stopped. */
    var soundBytesRead = 0L

    /** Adds an own sound as an upload under Configure does; returns how alarms name it. */
    fun addSound(name: String, file: ByteArray, announced: ByteArray = file): String {
        val id = id("sound")
        val sha256 =
            java.security.MessageDigest.getInstance("SHA-256").digest(announced).joinToString("") {
                "%02x".format(it)
            }
        sounds[id] = Sound(id, name, announced.size.toLong(), sha256) to file
        return "own:$id"
    }

    fun soundsChanged() = PushMessage.SoundsChanged(id("message"), clock.now(), SoundsChangedData)

    /** The weekly silent end-to-end test. */
    fun check() = PushMessage.Check(id("message"), clock.now(), CheckData(id("check")))

    override suspend fun report(id: String): Report {
        online()
        return Report(history)
    }

    override suspend fun reportCrash(id: String, body: CrashReport) {
        online()
        crashes += body
    }

    override suspend fun sounds(installationId: String): SoundList {
        online()
        return SoundList(sounds.values.map { it.first })
    }

    override suspend fun sound(id: String, installationId: String): ResponseBody {
        online()
        soundDownloads += id
        val file = sounds[id]?.second ?: refuse(404)
        val counting =
            object : java.io.FilterInputStream(file.inputStream()) {
                override fun read(b: ByteArray, off: Int, len: Int) =
                    super.read(b, off, len).also { if (it > 0) soundBytesRead += it }
            }
        return counting.source().buffer().asResponseBody("audio/ogg".toMediaType())
    }

    override suspend fun download(path: String): ResponseBody {
        online()
        downloads += path
        if (path != userPicture) refuse(404)
        return pictureBytes.toResponseBody("image/png".toMediaType())
    }

    override suspend fun haConfig(): HaConfig = refuse(404)

    companion object {
        /** A key with a recognizable, made-up secret; never a real one. */
        fun keyNamed(name: String) =
            InstallationKey(
                name.padEnd(11, 'A'),
                Base64Url.encode(
                    ByteArray(EnvelopeCrypto.KEY_SIZE) { (name.hashCode() + it).toByte() }
                ),
            )
    }
}
