package de.rimuru.avertly.testing

import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.hilt.work.HiltWorkerFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltAndroidRule
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.protocol.PushMessage
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule

/**
 * The real app on a device or emulator, with [FakeHa] behind the API and everything else real:
 * Keystore, stores, clock, Android's notifications, audio and lock screen. Set up like a user
 * would: notifications and full-screen alarms allowed, battery optimization off, paired. Each test
 * runs in its own process with cleared data. Subclasses are annotated with `@HiltAndroidTest` and
 * `@RunWith(AndroidJUnit4::class)`; test names are camel case, as dex before Android 11 refuses
 * spaces.
 */
abstract class DeviceTest {
    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var ha: FakeHa
    @Inject lateinit var installation: InstallationRepository
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var workerFactory: HiltWorkerFactory

    val context: Application = ApplicationProvider.getApplicationContext()
    val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Before
    fun startApp() {
        hilt.inject()
        // What AvertlyApp does at start
        WorkManager.initialize(
            context,
            Configuration.Builder().setWorkerFactory(workerFactory).build(),
        )
        notifications.createChannels()
        // What the setup asks the user to allow
        val app = context.packageName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shell("pm grant $app android.permission.POST_NOTIFICATIONS")
        }
        shell("appops set $app USE_FULL_SCREEN_INTENT allow")
        shell("cmd deviceidle whitelist +$app")
        runBlocking { installation.fetchKey(installation.ensureRegistered()) }
    }

    @After
    fun unlock() {
        device.wakeUp()
        shell("wm dismiss-keyguard")
    }

    fun shell(command: String): String = device.executeShellCommand(command)

    /** HA sends [message] through the Companion app. */
    fun receive(message: PushMessage) {
        context.sendBroadcast(ha.push(context, message))
    }

    /** Waits up to 10 seconds for [condition], as Android does things in its own time. */
    fun waitFor(what: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 10_000
        while (!condition()) {
            if (SystemClock.uptimeMillis() > end) fail("Waited 10 s in vain for $what")
            SystemClock.sleep(100)
        }
    }
}
