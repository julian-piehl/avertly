package de.rimuru.avertly.data.alarms

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.report.AppLog
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** Queues what must reach HA even after the process dies or the device restarts. */
@Singleton
class AlarmWork @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val workManager
        get() = WorkManager.getInstance(context)

    fun report(alarmId: String, status: AlarmStatus, ts: Long) =
        deliver(Delivery(alarmId, status, ts), ExistingWorkPolicy.KEEP)

    fun end(alarmId: String) = deliver(Delivery(alarmId, null, 0), ExistingWorkPolicy.KEEP)

    /** One sync at a time; a newer request replaces a waiting one. */
    fun sync() =
        enqueue("sync", OneTimeWorkRequestBuilder<AlarmSyncWorker>(), ExistingWorkPolicy.REPLACE)

    /**
     * Sends the reports and ends that failed before now, instead of after their backoff, which
     * grows to hours: for when HA is likely reachable again, e.g. another call got through.
     */
    suspend fun retryWaiting() {
        val query =
            WorkQuery.Builder.fromTags(listOf(TAG_DELIVERY))
                .addStates(listOf(WorkInfo.State.ENQUEUED))
                .build()
        workManager
            .getWorkInfosFlow(query)
            .first()
            .filter { it.runAttemptCount > 0 }
            .mapNotNull { Delivery.of(it.tags) }
            // Anew, so the backoff starts over
            .forEach { deliver(it, ExistingWorkPolicy.REPLACE) }
    }

    private fun deliver(delivery: Delivery, policy: ExistingWorkPolicy) =
        enqueue(
            delivery.name,
            OneTimeWorkRequestBuilder<AlarmReportWorker>().setInputData(delivery.input).apply {
                delivery.tags.forEach(::addTag)
            },
            policy,
        )

    private fun enqueue(
        name: String,
        builder: OneTimeWorkRequest.Builder,
        policy: ExistingWorkPolicy,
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

    /**
     * A status report, or ending the alarm for everyone without [status]. Its tags repeat the
     * input, since WorkManager only tells the tags of waiting work.
     */
    private data class Delivery(val alarmId: String, val status: AlarmStatus?, val ts: Long) {
        val name
            get() = if (status == null) "end-$alarmId" else "report-$alarmId-${status.name}"

        val input
            get() =
                if (status == null) workDataOf(KEY_ALARM to alarmId)
                else workDataOf(KEY_ALARM to alarmId, KEY_STATUS to status.name, KEY_TS to ts)

        val tags
            get() =
                listOfNotNull(
                    TAG_DELIVERY,
                    "$KEY_ALARM:$alarmId",
                    status?.let { "$KEY_STATUS:${it.name}" },
                    "$KEY_TS:$ts",
                )

        companion object {
            fun of(tags: Set<String>): Delivery? {
                fun value(key: String) = tags.firstNotNullOfOrNull {
                    it.removePrefix("$key:").takeIf { v -> v != it }
                }
                return Delivery(
                    value(KEY_ALARM) ?: return null,
                    value(KEY_STATUS)?.let(AlarmStatus::valueOf),
                    value(KEY_TS)?.toLongOrNull() ?: 0,
                )
            }
        }
    }

    companion object {
        const val KEY_ALARM = "alarm_id"
        const val KEY_STATUS = "status"
        const val KEY_TS = "ts"
        private const val TAG_DELIVERY = "alarm-delivery"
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
    private val work: AlarmWork,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val alarmId = inputData.getString(AlarmWork.KEY_ALARM) ?: return Result.failure()
        val status = inputData.getString(AlarmWork.KEY_STATUS)?.let(AlarmStatus::valueOf)
        val call =
            if (status == null) repository.end(alarmId)
            else repository.report(alarmId, status, inputData.getLong(AlarmWork.KEY_TS, 0))
        // HA answered: the others waiting need not wait for their backoff
        if (call.answered) work.retryWaiting()
        return when (call) {
            is AlarmCall.Done -> Result.success()
            // Unknown or already cleaned up in HA, or not allowed: nothing left to deliver
            is AlarmCall.Refused -> {
                AppLog.i(TAG, "Alarm report refused: HTTP ${call.code}")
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
    private val work: AlarmWork,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (val call = sync.get().sync()) {
            AlarmCall.Retry -> Result.retry()
            else -> {
                // HA answered: the reports waiting need not wait for their backoff
                if (call.answered) work.retryWaiting()
                Result.success()
            }
        }
}

/** Brings the active alarms in line with HA. */
interface AlarmSync {
    suspend fun sync(): AlarmCall<Unit>
}
