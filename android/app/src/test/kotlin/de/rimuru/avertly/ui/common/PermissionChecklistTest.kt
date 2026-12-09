package de.rimuru.avertly.ui.common

import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The reliability checklist: docs/technical/android-app.md#self-test. */
@RunWith(AndroidJUnit4::class)
// Robolectric's system service never grants full-screen alarms, which Android 14 made a check
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class PermissionChecklistTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    @Before
    fun readyPhone() {
        shadowOf(compose.activity.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(compose.activity.packageName, true)
    }

    @Test
    fun `a turned down alarm channel is listed with its fix`() {
        compose.activity
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    AlarmNotifications.CHANNEL_ALARM,
                    "Alarms",
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        compose.setContent { PermissionChecklist() }

        compose.onNodeWithText(text(R.string.permission_alarm_categories)).assertExists()
        compose.onAllNodesWithText(text(R.string.fix)).assertCountEquals(1)
        compose.onNodeWithText(text(R.string.fix)).performClick()
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.action)
    }

    @Test
    fun `Do Not Disturb that mutes alarms is listed with its settings`() {
        shadowOf(compose.activity.getSystemService(AudioManager::class.java))
            .setIsStreamMute(AudioManager.STREAM_ALARM, true)
        compose.setContent { PermissionChecklist() }

        compose.onNodeWithText(text(R.string.permission_alarm_sound)).assertExists()
        compose.onAllNodesWithText(text(R.string.fix)).assertCountEquals(1)
        compose.onNodeWithText(text(R.string.fix)).performClick()
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS, opened.action)
    }
}
