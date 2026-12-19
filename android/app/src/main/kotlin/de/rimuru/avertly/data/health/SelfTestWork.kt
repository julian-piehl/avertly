package de.rimuru.avertly.data.health

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmRepository
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Runs the self-test daily and on demand; the daily run also keeps the login fresh. */
@Singleton
class SelfTestWork @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val workManager
        get() = WorkManager.getInstance(context)

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Kept when already scheduled, so the daily rhythm does not restart on every app start. */
    fun schedule() =
        workManager.enqueueUniquePeriodicWork(
            DAILY,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SelfTestWorker>(1, TimeUnit.DAYS)
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build(),
        )

    /**
     * Fetches and confirms a new key right away. A waiting check absorbs further ones, so stray
     * broadcasts cannot pile up.
     */
    fun checkKey() =
        workManager.enqueueUniqueWork(
            KEY,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<KeySyncWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build(),
        )

    /**
     * Runs the self-test and reports it as the answer to HA's silent test [checkId], received just
     * now. A newer check replaces a waiting one; only the latest counts.
     */
    fun answer(checkId: String) =
        workManager.enqueueUniqueWork(
            CHECK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SelfTestWorker>()
                .setInputData(
                    workDataOf(
                        KEY_CHECK to checkId,
                        KEY_RECEIVED to SystemClock.elapsedRealtime(),
                        KEY_BOOT to bootCount(context),
                    )
                )
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build(),
        )

    /** A newer request replaces a waiting one. */
    fun now() =
        workManager.enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SelfTestWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build(),
        )

    companion object {
        const val KEY_CHECK = "check_id"
        const val KEY_RECEIVED = "check_received"
        const val KEY_BOOT = "check_boot"
        private const val DAILY = "self-test"
        private const val NOW = "self-test-now"
        private const val KEY = "key-check"
        private const val CHECK = "check"
        private const val BACKOFF_MINUTES = 1L
    }
}

@HiltWorker
class SelfTestWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val selfTest: SelfTest,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (
            selfTest.run(
                inputData.getString(SelfTestWork.KEY_CHECK),
                checkAge(
                    receivedAt = inputData.getLong(SelfTestWork.KEY_RECEIVED, -1),
                    receivedBoot = inputData.getInt(SelfTestWork.KEY_BOOT, -1),
                    now = SystemClock.elapsedRealtime(),
                    boot = bootCount(applicationContext),
                ),
            )
        ) {
            AlarmCall.Retry -> Result.retry()
            else -> Result.success()
        }
}

/** Android's count of boots; -1 where unknown, which then cannot tell restarts apart. */
private fun bootCount(context: Context) =
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

/**
 * Whole seconds since the check was received, by the clock since boot; null if unknown or the
 * device restarted in between, which resets that clock.
 */
internal fun checkAge(receivedAt: Long, receivedBoot: Int, now: Long, boot: Int): Long? =
    if (receivedAt < 0 || boot != receivedBoot || now < receivedAt) null
    else (now - receivedAt) / 1000

@HiltWorker
class KeySyncWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AlarmRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (repository.syncKey()) {
            AlarmCall.Retry -> Result.retry()
            else -> Result.success()
        }
}
