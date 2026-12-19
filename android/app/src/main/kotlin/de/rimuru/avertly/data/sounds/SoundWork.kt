package de.rimuru.avertly.data.sounds

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.alarms.AlarmCall
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs own sounds once the device has network: after `sounds_changed`, or a sound found missing.
 */
@Singleton
class SoundWork @Inject constructor(@param:ApplicationContext private val context: Context) {
    /** One at a time; a newer request replaces a waiting one, so changes are never missed. */
    fun sync() =
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SoundSyncWorker>()
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        BACKOFF_MINUTES,
                        TimeUnit.MINUTES,
                    )
                    .build(),
            )

    private companion object {
        const val NAME = "sound-sync"
        const val BACKOFF_MINUTES = 1L
    }
}

@HiltWorker
class SoundSyncWorker
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val store: SoundStore,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (store.sync()) {
            AlarmCall.Retry -> Result.retry()
            else -> Result.success()
        }
}
