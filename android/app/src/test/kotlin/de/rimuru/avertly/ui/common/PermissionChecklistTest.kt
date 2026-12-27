package de.rimuru.avertly.ui.common

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.R
import de.rimuru.avertly.alarm.AlarmNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The reliability checklist: docs/technical/system/reliability.md#self-test. */
@RunWith(AndroidJUnit4::class)
// Robolectric's system service never grants full-screen alarms, which Android 14 made a check
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class PermissionChecklistTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    @Before
    fun readyDevice() {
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
        compose.setContent { PermissionChecklist(localNetworkNeeded = false) }

        compose.onNodeWithText(text(R.string.permission_alarm_categories)).assertExists()
        compose.onAllNodesWithText(text(R.string.fix)).assertCountEquals(1)
        compose.onNodeWithText(text(R.string.fix)).performClick()
        // Straight to the channel that is off, not the list of all of them
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened.action)
        assertEquals(
            AlarmNotifications.CHANNEL_ALARM,
            opened.getStringExtra(Settings.EXTRA_CHANNEL_ID),
        )
    }

    @Test
    fun `Do Not Disturb that mutes alarms is listed with its settings`() {
        shadowOf(compose.activity.getSystemService(AudioManager::class.java))
            .setIsStreamMute(AudioManager.STREAM_ALARM, true)
        compose.setContent { PermissionChecklist(localNetworkNeeded = false) }

        compose.onNodeWithText(text(R.string.permission_alarm_sound)).assertExists()
        compose.onAllNodesWithText(text(R.string.fix)).assertCountEquals(1)
        compose.onNodeWithText(text(R.string.fix)).performClick()
        // First what to change there, since Android's page does not say
        compose.onNodeWithText(text(R.string.do_not_disturb_steps)).assertExists()
        assertNull(shadowOf(compose.activity).nextStartedActivity)

        compose.onNodeWithText(text(R.string.open_settings)).performClick()
        compose.waitForIdle()
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS, opened.action)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.CINNAMON_BUN])
    fun `local network access is listed while an address is local, and asked for`() {
        compose.setContent { PermissionChecklist(localNetworkNeeded = true) }

        compose.onNodeWithText(text(R.string.permission_local_network)).assertExists()
        // The other fix is full-screen alarms, never granted by Robolectric
        compose.onAllNodesWithText(text(R.string.fix))[1].performClick()
        val asked = shadowOf(compose.activity).lastRequestedPermission
        assertEquals(
            listOf(Manifest.permission.ACCESS_LOCAL_NETWORK),
            asked.requestedPermissions.toList(),
        )
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.CINNAMON_BUN])
    fun `local network access is not listed without a local address or once granted`() {
        var needed by mutableStateOf(false)
        compose.setContent { PermissionChecklist(localNetworkNeeded = needed) }
        compose.onNodeWithText(text(R.string.permission_local_network)).assertDoesNotExist()

        shadowOf(compose.activity.application)
            .grantPermissions(Manifest.permission.ACCESS_LOCAL_NETWORK)
        needed = true
        compose.onNodeWithText(text(R.string.permission_local_network)).assertExists()
        compose.onAllNodesWithText(text(R.string.fix)).assertCountEquals(1)
    }
}
