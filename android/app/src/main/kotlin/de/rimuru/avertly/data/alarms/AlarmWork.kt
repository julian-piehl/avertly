package de.rimuru.avertly.data.alarms

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.protocol.AlarmStatus
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** Queues what must reach HA even after the process dies or the phone restarts. */
@Singleton
class AlarmWork @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val workManager
        get() = WorkManager.getInstance(context)

    fun report(alarmId: String, status: AlarmStatus, ts: Long) =
        enqueue(
            "report-$alarmId-${status.name}",
            OneTimeWorkRequestBuilder<AlarmReportWorker>()
                .setInputData(
                    workDataOf(KEY_ALARM to alarmId, KEY_STATUS to status.name, KEY_TS to ts)
                ),
        )

    fun end(alarmId: String) =
        enqueue(
            "end-$alarmId",
            OneTimeWorkRequestBuilder<AlarmReportWorker>()
                .setInputData(workDataOf(KEY_ALARM to alarmId)),
        )

    /** One sync at a time; a newer request replaces a waiting one. */
    fun sync() =
        enqueue("sync", OneTimeWorkRequestBuilder<AlarmSyncWorker>(), ExistingWorkPolicy.REPLACE)

    private fun enqueue(
        name: String,
        builder: OneTimeWorkRequest.Builder,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP,
    ) {
        val request =
            builder
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
        workManager.enqueueUniqueWork(name, policy, request)
    }

    companion object {
        const val KEY_ALARM = "alarm_id"
        const val KEY_STATUS = "status"
        const val KEY_TS = "ts"
        private const val BACKOFF_SECONDS = 15L
    }
}

/** Sends a status report, or ends the alarm for everyone when no status is given. */
@HiltWorker
class AlarmReportWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AlarmRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val alarmId = inputData.getString(AlarmWork.KEY_ALARM) ?: return Result.failure()
        val status = inputData.getString(AlarmWork.KEY_STATUS)?.let(AlarmStatus::valueOf)
        val call =
            if (status == null) repository.end(alarmId)
            else repository.report(alarmId, status, inputData.getLong(AlarmWork.KEY_TS, 0))
        return when (call) {
            is AlarmCall.Done -> Result.success()
            // Unknown or already cleaned up in HA, or not allowed: nothing left to deliver
            is AlarmCall.Refused -> {
                Log.i(TAG, "Alarm report refused: HTTP ${call.code}")
                Result.success()
            }
            AlarmCall.Retry -> Result.retry()
            AlarmCall.SignedOut -> Result.failure()
        }
    }

    private companion object {
        const val TAG = "AlarmWork"
    }
}

/** Brings the active alarms in line with HA. */
@HiltWorker
class AlarmSyncWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    // A provider breaks the cycle controller → work → worker → controller
    private val sync: Provider<AlarmSync>,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (sync.get().sync()) {
            AlarmCall.Retry -> Result.retry()
            else -> Result.success()
        }
}

/** Implemented by the alarm controller, which owns the active alarms. */
interface AlarmSync {
    suspend fun sync(): AlarmCall<Unit>
}
