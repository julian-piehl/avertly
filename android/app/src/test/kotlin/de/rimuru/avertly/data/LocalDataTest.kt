package de.rimuru.avertly.data

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmHistory
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.EndedData
import de.rimuru.avertly.data.protocol.PushMessage
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.testing.AppTest
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** "Reset and log out": docs/technical/security.md#android. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LocalDataTest : AppTest() {
    @Inject lateinit var localData: LocalData
    @Inject lateinit var active: ActiveAlarms
    @Inject lateinit var history: AlarmHistory
    @Inject lateinit var sounds: SoundStore
    @Inject lateinit var keys: KeyStorage

    @Test
    fun `nothing of the previous user stays on the device`() = test {
        val sound =
            ha.addSound(
                "Doorbell",
                context.resources.openRawResource(R.raw.sound_glass).readBytes(),
            )
        receive(ha.soundsChanged())
        val ringing = ha.alarm()
        receive(ringing)
        val done = ha.alarm()
        receive(done)
        ha.end(done.data.alarmId)
        receive(PushMessage.Ended(ha.id("message"), clock.now(), EndedData(done.data.alarmId)))
        assertTrue(active.load().isNotEmpty() && history.load().isNotEmpty())
        assertTrue(sounds.loaded(sound.removePrefix("own:")))

        localData.forget()
        settle()

        assertTrue(active.load().isEmpty())
        assertTrue(history.load().isEmpty())
        assertFalse(File(context.filesDir, "sounds").exists())
        assertTrue(sounds.sounds.value.isEmpty())
        assertNull(keys.kid())
        assertNull(installation.local.first().id)
        assertEquals(
            0,
            shadowOf(context.getSystemService(NotificationManager::class.java))
                .allNotifications
                .size,
        )
        // A push for the old installation finds no key to open it
        receive(ringing)
        assertTrue(active.load().isEmpty())
    }

    @Test
    fun `a shared bug report is deleted too`() = test {
        val shared = File(context.cacheDir, "reports/avertly-report.txt")
        shared.parentFile!!.mkdirs()
        shared.writeText("installation_id: abc")

        localData.forget()

        assertFalse(shared.exists())
    }

    @Test
    fun `reports still waiting for HA are dropped`() = test {
        ha.reachable = false
        receive(ha.alarm())
        assertTrue(queuedWork().any { "alarm-delivery" in it.tags })

        localData.forget()
        settle()

        assertTrue(queuedWork().none { "alarm-delivery" in it.tags })
    }
}
