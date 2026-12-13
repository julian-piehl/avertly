package de.rimuru.avertly.alarm

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.MainActivity
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmSound
import de.rimuru.avertly.domain.alarm.BuiltInSound
import de.rimuru.avertly.ui.common.alarmPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `info and fallback channels ring with the app's sounds`() {
        val manager = context.getSystemService(NotificationManager::class.java)
        assertEquals(
            AlarmNotifications.rawSound(context, AlarmNotifications.SOUND_INFO),
            manager.getNotificationChannel(AlarmNotifications.CHANNEL_INFO).sound,
        )
        assertEquals(
            AlarmNotifications.rawSound(context, AlarmNotifications.SOUND_FALLBACK),
            manager.getNotificationChannel(AlarmNotifications.CHANNEL_FALLBACK).sound,
        )
        assertEquals(
            AlarmNotifications.rawSound(context, AlarmNotifications.SOUND_ALERT_FALLBACK),
            manager.getNotificationChannel(AlarmNotifications.CHANNEL_ALERT_FALLBACK).sound,
        )
    }

    @Test
    fun `an emergency's fallback rings through everything, an alert's follows the phone profile`() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val emergency = manager.getNotificationChannel(AlarmNotifications.CHANNEL_FALLBACK)
        assertEquals(AudioAttributes.USAGE_ALARM, emergency.audioAttributes.usage)
        assertTrue(emergency.canBypassDnd())
        // The ring stream is muted on vibrate and silent; Android then only vibrates
        val alert = manager.getNotificationChannel(AlarmNotifications.CHANNEL_ALERT_FALLBACK)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_RINGTONE, alert.audioAttributes.usage)
        assertFalse(alert.canBypassDnd())
        assertTrue(alert.shouldVibrate())
    }

    @Test
    fun `every sound named by a channel or the alarms exists`() {
        // Channels keep a name for good, so a missing file would make them silent
        val names =
            listOf(
                AlarmNotifications.SOUND_INFO,
                AlarmNotifications.SOUND_FALLBACK,
                AlarmNotifications.SOUND_ALERT_FALLBACK,
            ) +
                BuiltInSound.entries.mapNotNull {
                    (AlarmSound.of(
                            AlarmContent("a", "t", Level.ALERT, "x", started = 0, sound = it.key)
                        ) as? AlarmSound.Bundled)
                        ?.resource
                }
        for (name in names) {
            assertNotEquals(
                name,
                0,
                context.resources.getIdentifier(name, "raw", context.packageName),
            )
        }
    }
}
