package de.rimuru.avertly.testing

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltAndroidRule
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.alarm.AlarmService
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.protocol.PushMessage
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/**
 * The real app on Robolectric with [FakeHa] behind the API: set up and paired, with notifications
 * allowed. Tests act like Android and HA do (pushes, taps, time) and check what the user and HA
 * get. Subclasses are annotated with `@HiltAndroidTest` and `@RunWith(AndroidJUnit4::class)`.
 */
abstract class AppTest {
    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var ha: FakeHa
    @Inject lateinit var clock: TestClock
    @Inject lateinit var dispatcher: TestDispatcher
    @Inject lateinit var installation: InstallationRepository
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var workerFactory: HiltWorkerFactory

    val context: Application = ApplicationProvider.getApplicationContext()

    private val workManager
        get() = WorkManager.getInstance(context)

    @Before
    fun startApp() {
        hilt.inject()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setWorkerFactory(workerFactory)
                .setExecutor(SynchronousExecutor())
                .setTaskExecutor(SynchronousExecutor())
                .setWorkerCoroutineContext(dispatcher)
                .build(),
        )
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // What AvertlyApp does at start
        notifications.createChannels()
    }

    /** Runs [block] once the app went through its setup with [ha]. */
    fun test(block: suspend TestScope.() -> Unit) =
        runTest(dispatcher) {
            val id = installation.ensureRegistered()
            installation.fetchKey(id)
            block()
        }

    /** HA sends [message] through the Companion app; returns once the app handled it. */
    suspend fun TestScope.receive(
        message: PushMessage,
        push: (Context) -> android.content.Intent = { ha.push(it, message) },
    ) {
        context.sendBroadcast(push(context))
        settle()
    }

    /**
     * Lets everything started so far finish: coroutines, main thread and queued work whose
     * conditions are met. Work that fails waits for its retry, see [retryWork].
     */
    suspend fun TestScope.settle() {
        val ran = mutableSetOf<UUID>()
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            testScheduler.advanceUntilIdle()
            val waiting = queuedWork().filter { it.id !in ran && it.runAttemptCount == 0 }
            if (waiting.isEmpty()) break
            waiting.forEach {
                ran += it.id
                WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(it.id)
            }
        }
    }

    /** Retries work that failed, as WorkManager would after its backoff. */
    suspend fun TestScope.retryWork() {
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        queuedWork().forEach {
            driver.setInitialDelayMet(it.id)
            driver.setAllConstraintsMet(it.id)
        }
        settle()
    }

    fun queuedWork(): List<WorkInfo> =
        workManager.getWorkInfos(WorkQuery.fromStates(WorkInfo.State.ENQUEUED)).get()

    /** The app asked Android to start the ringing service since the last call. */
    fun startedRinging(): Boolean {
        var started = false
        while (true) {
            val intent = shadowOf(context).nextStartedService ?: break
            if (intent.component?.className == AlarmService::class.java.name) started = true
        }
        return started
    }

    fun notification(alarmId: String): Notification? =
        shadowOf(context.getSystemService(NotificationManager::class.java))
            .getNotification(notifications.id(alarmId))

    val Notification.title
        get() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    val Notification.text
        get() =
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
}
