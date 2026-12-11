package de.rimuru.avertly.alarm

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.graphics.drawable.Icon
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.MainActivity
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.ui.common.alarmPalette
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Alarm notifications: docs/technical/android-app.md#alarms. */
@RunWith(AndroidJUnit4::class)
class AlarmNotificationsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val notifications = AlarmNotifications(context)

    @Before
    fun channels() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifications.createChannels()
    }

    private fun shown(alarm: AlarmContent) =
        notifications.showInfo(alarm, 0).let {
            shadowOf(context.getSystemService(NotificationManager::class.java))
                .getNotification(notifications.id(alarm.alarmId))
        }

    @Test
    fun `the alarm's own icon and color`() {
        val notification =
            shown(
                AlarmContent(
                    "a",
                    "t",
                    Level.INFO,
                    "Find my phone",
                    started = 0,
                    icon = "mdi:cellphone-sound",
                    color = "teal",
                )
            )
        assertEquals(Icon.TYPE_BITMAP, notification.smallIcon.type)
        assertEquals(alarmPalette("teal")!!.light.mark.toArgb(), notification.color)
    }

    @Test
    fun `without them, or unknown ones, the level's`() {
        val notification =
            shown(
                AlarmContent(
                    "a",
                    "t",
                    Level.INFO,
                    "Doorbell",
                    started = 0,
                    icon = "mdi:no-such-icon",
                    color = "white",
                )
            )
        assertEquals(R.drawable.ic_info, notification.smallIcon.resId)
        assertEquals(ContextCompat.getColor(context, R.color.level_info), notification.color)
    }

    @Test
    fun `an info notification opens the app`() {
        val notification = shown(AlarmContent("a", "t", Level.INFO, "Doorbell", started = 0))
        assertEquals(
            MainActivity::class.java.name,
            shadowOf(notification.contentIntent).savedIntent.component?.className,
        )
    }
}
