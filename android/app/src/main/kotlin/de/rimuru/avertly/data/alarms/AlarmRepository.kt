package de.rimuru.avertly.data.alarms

import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.auth.InvalidGrantException
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.protocol.CrashReport
import de.rimuru.avertly.data.protocol.EndRequest
import de.rimuru.avertly.data.protocol.KeyConfirmation
import de.rimuru.avertly.data.protocol.ReportEntry
import de.rimuru.avertly.data.protocol.SelfTestReport
import de.rimuru.avertly.data.protocol.Sound
import de.rimuru.avertly.data.protocol.StatusReport
import de.rimuru.avertly.data.protocol.TestAlarmRequest
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.data.report.AppLog
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import retrofit2.HttpException

/** How an alarm API call went, as far as the caller needs to know. */
sealed interface AlarmCall<out T> {
    data class Done<T>(val value: T) : AlarmCall<T>

    /** HA rejected it for good, e.g. the alarm is unknown or may not be ended from the app. */
    data class Refused(val code: Int) : AlarmCall<Nothing>

    /** Network, address or server trouble: worth trying again later. */
    data object Retry : AlarmCall<Nothing>

    /** No login any more, or not registered: retrying will not help. */
    data object SignedOut : AlarmCall<Nothing>

    /** HA was reached, whatever it said. */
    val answered
        get() = this is Done || this is Refused
}

/** The integration's endpoints for this installation's alarms and health. */
@Singleton
class AlarmRepository
@Inject
constructor(
    private val api: AvertlyApi,
    private val installation: InstallationRepository,
    private val keys: KeyStorage,
    private val work: AlarmWork,
) {

    suspend fun active(): AlarmCall<List<Alarm>> = call { api.alarms(it, active = true).alarms }

    /** Alarms sent to this installation that HA still keeps, ended ones included. */
    suspend fun history(): AlarmCall<List<Alarm>> = call { api.alarms(it, active = false).alarms }

    suspend fun details(alarmId: String): AlarmCall<Alarm> = call { api.alarm(alarmId, it) }

    suspend fun report(alarmId: String, status: AlarmStatus, ts: Long): AlarmCall<Unit> = call {
        api.reportStatus(alarmId, StatusReport(it, status, ts))
    }

    suspend fun end(alarmId: String): AlarmCall<Unit> = call { api.end(alarmId, EndRequest(it)) }

    /** Asks HA to ring this device through the normal path; returns the alarm's ID. */
    suspend fun test(title: String, text: String, delay: Int = 0): AlarmCall<String> = call {
        api.testAlarm(it, TestAlarmRequest(title, text, delay)).alarmId
    }

    /** Answered with HA's versions, see docs/technical/development/releases.md. */
    suspend fun reportSelfTest(report: SelfTestReport): AlarmCall<Versions> = call {
        api.reportSelfTest(it, report)
    }

    /** HA's history of this installation, for the bug report. */
    suspend fun report(): AlarmCall<List<ReportEntry>> = call { api.report(it).entries }

    suspend fun reportCrash(crash: CrashReport): AlarmCall<Unit> = call {
        api.reportCrash(it, crash)
    }

    /** Own sounds in HA, to load in advance. */
    suspend fun sounds(): AlarmCall<List<Sound>> = call { api.sounds(it).sounds }

    /** An own sound's file, or null if HA sends more than [limit] bytes; it stops reading there. */
    suspend fun soundFile(id: String, limit: Long): AlarmCall<ByteArray?> = call { installationId ->
        api.sound(id, installationId).use { body -> body.byteStream().readAtMost(limit) }
    }

    /**
     * Asks for a new key when HA wants one or uses a key this device does not hold: stored first,
     * then confirmed, so HA switches only once this device can decrypt with it
     * (docs/technical/system/protocol.md#keys). The check itself never carries key material, so
     * stray broadcasts with made-up key IDs cost only the check.
     */
    suspend fun syncKey(): AlarmCall<Unit> = call { id ->
        val state = api.keyState(id)
        val stored = keys.kid()
        if (stored != null && stored == state.kid) {
            // HA encrypts with the stored key, e.g. after a confirmation whose answer got lost
            keys.confirmed()
            if (!state.renew) return@call
        }
        val key = api.newKey(id).decoded
        keys.rotate(key)
        api.confirmKey(id, KeyConfirmation(key.kid))
        keys.confirmed()
        AppLog.i(TAG, "Key renewed: ${key.kid}")
        // HA used a key this device did not hold (lost, or taken with this login elsewhere): alarms
        // sent with it only come through the sync
        if (stored != state.kid) work.sync()
    }

    private suspend fun <T> call(block: suspend (installationId: String) -> T): AlarmCall<T> {
        val id = installation.local.first().id ?: return AlarmCall.SignedOut
        return try {
            AlarmCall.Done(block(id))
        } catch (e: HttpException) {
            if (e.code() in 400..499 && e.code() != 408 && e.code() != 429)
                AlarmCall.Refused(e.code())
            else AlarmCall.Retry
        } catch (_: InvalidGrantException) {
            AlarmCall.SignedOut
        } catch (_: IOException) {
            // Includes NoAddress: the device may reach HA again on another network
            AlarmCall.Retry
        }
    }
}

private const val TAG = "AlarmRepository"

/** All of the stream, or null as soon as it is longer than [limit]. */
private fun InputStream.readAtMost(limit: Long): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > limit) return null
        out.write(buffer, 0, read)
    }
}
