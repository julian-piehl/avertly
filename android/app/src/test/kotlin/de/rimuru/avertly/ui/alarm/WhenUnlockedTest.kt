package de.rimuru.avertly.ui.alarm

import android.app.Activity
import android.app.KeyguardManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Ending for everyone from the lock screen: docs/technical/security.md#android. */
@RunWith(AndroidJUnit4::class)
class WhenUnlockedTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val keyguard = shadowOf(activity.getSystemService(KeyguardManager::class.java))
    private var ran = 0

    @Test
    fun `on an unlocked device it runs at once`() {
        activity.whenUnlocked { ran++ }
        assertEquals(1, ran)
    }

    @Test
    fun `on a locked device it waits for unlocking`() {
        keyguard.setKeyguardLocked(true)
        keyguard.setIsKeyguardSecure(true)
        activity.whenUnlocked { ran++ }
        assertEquals(0, ran)

        keyguard.setKeyguardLocked(false)
        assertEquals(1, ran)
    }
}
