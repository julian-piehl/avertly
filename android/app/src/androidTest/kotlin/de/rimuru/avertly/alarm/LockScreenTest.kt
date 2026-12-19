package de.rimuru.avertly.alarm

import android.app.KeyguardManager
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.testing.DeviceTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What Robolectric only simulates: docs/technical/android-app.md#receiving-and-alarming. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LockScreenTest : DeviceTest() {
    private val keyguard
        get() = context.getSystemService(KeyguardManager::class.java)

    private val power
        get() = context.getSystemService(PowerManager::class.java)

    @Test
    fun anEmergencyTurnsTheScreenOnAndShowsOverTheLockScreen() {
        device.sleep()
        waitFor("the locked device") { keyguard.isKeyguardLocked && !power.isInteractive }

        receive(ha.alarm("Fire in the kitchen"))

        // The app's own window, not its notification on the lock screen
        val screen =
            device.wait(
                Until.findObject(By.pkg(context.packageName).text("Fire in the kitchen")),
                10_000,
            )
        assertNotNull("alarm screen shown", screen)
        assertTrue("screen on", power.isInteractive)
        assertTrue("still locked", keyguard.isKeyguardLocked)
    }
}
