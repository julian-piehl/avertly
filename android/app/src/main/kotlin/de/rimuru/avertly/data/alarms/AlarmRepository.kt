package de.rimuru.avertly.data.alarms

import android.util.Log
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.auth.InvalidGrantException
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.keys.InstallationKey
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.Alarm
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.protocol.EndRequest
import de.rimuru.avertly.data.protocol.KeyConfirmation
import de.rimuru.avertly.data.protocol.SelfTestReport
import de.rimuru.avertly.data.protocol.StatusReport
import de.rimuru.avertly.data.protocol.TestAlarmRequest
import java.io.IOException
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

    /** Asks HA to ring this phone through the normal path; returns the alarm's ID. */
    suspend fun test(title: String, text: String, delay: Int = 0): AlarmCall<String> = call {
        api.testAlarm(it, TestAlarmRequest(title, text, delay)).alarmId
    }

    suspend fun reportSelfTest(report: SelfTestReport): AlarmCall<Unit> = call {
        api.reportSelfTest(it, report)
    }

    /**
     * Takes a key HA has pending: stored first, then confirmed, so HA switches only once this phone
     * can decrypt with it (docs/technical/protocol.md#keys).
     */
    suspend fun syncKey(): AlarmCall<Unit> = call { id ->
        val set = api.key(id)
        val stored = keys.kid()
        val pending = set.pending
        val adopted = pending ?: set.current
        if (stored != adopted.kid) {
            // Out of step without a pending key, e.g. a confirmation got through but its answer was
            // lost
            keys.rotate(InstallationKey(adopted.kid, Base64Url.decode(adopted.key)))
        }
        if (pending != null) {
            api.confirmKey(id, KeyConfirmation(pending.kid))
            Log.i(TAG, "Key renewed")
        }
        // Confirmed or adopted: HA encrypts with the stored key now
        keys.confirmed()
        // Only a key that was new here can have come with alarms this phone could not read. Stray
        // broadcasts with made-up key IDs end at the key check and never reach the sync.
        if (stored != adopted.kid) work.sync()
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
            // Includes NoAddress: the phone may reach HA again on another network
            AlarmCall.Retry
        }
    }
}

private const val TAG = "AlarmRepository"
