package de.rimuru.avertly.alarm

import android.app.Notification
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.testing.AppTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android does not let the app start its ringing service. */
@HiltAndroidTest
@UninstallModules(ServiceModule::class)
@RunWith(AndroidJUnit4::class)
class ServiceRefusedTest : AppTest() {
    @BindValue @JvmField val refusing = ServiceStarter { false }

    @Test
    fun `an emergency rings as a notification instead`() = test {
        val push = ha.alarm()
        receive(push)

        val fallback = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_FALLBACK, fallback.channelId)
        assertNotNull(fallback.fullScreenIntent)
        assertTrue(fallback.flags and Notification.FLAG_INSISTENT != 0)
    }

    @Test
    fun `an alert rings as a notification that follows the device profile`() = test {
        val push = ha.alarm(level = Level.ALERT)
        receive(push)

        val fallback = notification(push.data.alarmId)!!
        assertEquals(AlarmNotifications.CHANNEL_ALERT_FALLBACK, fallback.channelId)
        assertNotNull(fallback.fullScreenIntent)
        assertTrue(fallback.flags and Notification.FLAG_INSISTENT != 0)
    }
}
