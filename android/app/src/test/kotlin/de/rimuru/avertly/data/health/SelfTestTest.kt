package de.rimuru.avertly.data.health

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.crypto.StorageEncryption
import de.rimuru.avertly.data.installation.ThisDevice
import de.rimuru.avertly.data.installation.VersionCheck
import de.rimuru.avertly.data.protocol.SelfTestCheck
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.testing.AppTest
import de.rimuru.avertly.testing.FakeHa
import javax.inject.Inject
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The daily check whether this device can ring: docs/technical/system/reliability.md#self-test. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
// Robolectric's system service never grants full-screen alarms, which Android 14 made a check
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class SelfTestTest : AppTest() {
    @Inject lateinit var work: SelfTestWork
    @Inject lateinit var encryption: StorageEncryption
    @Inject lateinit var versionCheck: VersionCheck
    @Inject lateinit var settings: ServerSettings

    private val power
        get() = shadowOf(context.getSystemService(PowerManager::class.java))

    private val warning
        get() =
            shadowOf(context.getSystemService(NotificationManager::class.java))
                .allNotifications
                .find {
                    it.channelId == AlarmNotifications.CHANNEL_SELF_TEST
                }

    @Before
    fun readyDevice() {
        power.setIgnoringBatteryOptimizations(context.packageName, true)
        power.setIgnoringBatteryOptimizations(COMPANION, true)
        // Google Play services, which deliver its pushes, as on devices with Google
        shadowOf(context.packageManager)
            .installPackage(PackageInfo().apply { packageName = PLAY_SERVICES })
        power.setIgnoringBatteryOptimizations(PLAY_SERVICES, true)
        // The Companion app is installed
        val launcher = ComponentName(COMPANION, "Launcher")
        shadowOf(context.packageManager).apply {
            addActivityIfNotPresent(launcher)
            addIntentFilterForActivity(
                launcher,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            )
        }
    }

    private suspend fun TestScope.selfTest() {
        work.now()
        settle()
    }

    private fun failed() = ha.selfTests.last().checks.filterNot(SelfTestCheck::ok).map { it.name }

    @Test
    fun `a failed check reaches HA and the user, and clears once fixed`() = test {
        installation.setSetupDone(true)
        power.setIgnoringBatteryOptimizations(context.packageName, false)
        selfTest()
        assertEquals(listOf(SelfTest.BATTERY_OPTIMIZATION), failed())
        assertEquals(true, warning != null)

        power.setIgnoringBatteryOptimizations(context.packageName, true)
        selfTest()
        assertEquals(emptyList<String>(), failed())
        assertNull(warning)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.CINNAMON_BUN])
    fun `blocked local network access is reported while an address is local`() = test {
        selfTest()
        assertFalse(SelfTest.LOCAL_NETWORK in failed())

        settings.update { AddressPolicy.entered("http://192.168.1.2:8123") }
        selfTest()
        assertTrue(SelfTest.LOCAL_NETWORK in failed())

        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        selfTest()
        assertFalse(SelfTest.LOCAL_NETWORK in failed())
    }

    @Test
    fun `a force-stopped Companion app is reported, since it drops every push`() = test {
        shadowOf(context.packageManager)
            .getInternalMutablePackageInfo(COMPANION)
            .applicationInfo!!
            .apply { flags = flags or ApplicationInfo.FLAG_STOPPED }
        selfTest()
        assertEquals(listOf(SelfTest.COMPANION_RUNNING), failed())
    }

    @Test
    fun `a Companion app under battery optimization is reported`() = test {
        power.setIgnoringBatteryOptimizations(COMPANION, false)
        selfTest()
        assertEquals(listOf(SelfTest.COMPANION_BATTERY), failed())
    }

    @Test
    fun `missing or restricted Google Play services are reported, as the Companion app needs them`() =
        test {
            power.setIgnoringBatteryOptimizations(PLAY_SERVICES, false)
            selfTest()
            assertEquals(listOf(SelfTest.PLAY_SERVICES), failed())

            shadowOf(context.packageManager).deletePackage(PLAY_SERVICES)
            selfTest()
            assertEquals(listOf(SelfTest.PLAY_SERVICES), failed())
        }

    @Test
    fun `stored secrets without the Keystore's protection are reported`() = test {
        encryption.keystore = false
        selfTest()
        assertEquals(listOf(SelfTest.KEYSTORE), failed())
    }

    @Test
    fun `during setup the setup screen shows problems, not a notification`() = test {
        power.setIgnoringBatteryOptimizations(context.packageName, false)
        selfTest()
        assertNull(warning)
    }

    @Test
    fun `HA's silent check is answered with a self-test report and shows nothing`() = test {
        val check = ha.check()
        receive(check)
        assertEquals(check.data.checkId, ha.selfTests.last().checkId)
        assertEquals(0L, ha.selfTests.last().checkAge)
        assertEquals(
            emptyList<Any>(),
            shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications,
        )
        assertNull(started)
    }

    @Test
    fun `a key renewal whose push got lost is picked up`() = test {
        ha.renewKey()
        selfTest()
        assertEquals(FakeHa.keyNamed("key2").kid, ha.currentKey.kid)
    }

    private fun posted(channel: String) =
        shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.find {
            it.channelId == channel
        }

    private fun clearNotifications() =
        context.getSystemService(NotificationManager::class.java).cancelAll()

    @Test
    fun `a newer version in HA is announced once`() = test {
        ha.versions = Versions("99.0.0", ThisDevice.appVersion)
        selfTest()
        assertNotNull(posted(AlarmNotifications.CHANNEL_UPDATES))

        clearNotifications()
        selfTest()
        assertNull(posted(AlarmNotifications.CHANNEL_UPDATES))
        assertEquals(emptyList<String>(), failed())
    }

    @Test
    fun `an app too old for HA is announced daily and reported to HA at once`() = test {
        ha.versions = Versions("99.0.0", "99.0.0")
        selfTest()
        assertNotNull(posted(AlarmNotifications.CHANNEL_COMPATIBILITY))
        assertEquals(listOf(SelfTest.COMPATIBLE), failed())

        clearNotifications()
        selfTest()
        assertNull(posted(AlarmNotifications.CHANNEL_COMPATIBILITY))
        passTime(24 * 3600L)
        selfTest()
        assertNotNull(posted(AlarmNotifications.CHANNEL_COMPATIBILITY))

        ha.versions = Versions(ThisDevice.appVersion, ThisDevice.appVersion)
        selfTest()
        assertNull(posted(AlarmNotifications.CHANNEL_COMPATIBILITY))
        assertEquals(emptyList<String>(), failed())
    }

    @Test
    fun `HA's own version is kept for the bug report`() = test {
        ha.versions = Versions(ThisDevice.appVersion, ThisDevice.appVersion, "2026.12.1")
        selfTest()
        assertEquals("2026.12.1", versionCheck.haVersion())

        // An integration from before the field
        ha.versions = Versions(ThisDevice.appVersion, ThisDevice.appVersion)
        selfTest()
        assertNull(versionCheck.haVersion())
    }

    private companion object {
        const val COMPANION = "io.homeassistant.companion.android"
        const val PLAY_SERVICES = "com.google.android.gms"
    }
}
