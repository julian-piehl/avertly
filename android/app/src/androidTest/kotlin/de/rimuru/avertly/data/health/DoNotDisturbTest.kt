package de.rimuru.avertly.data.health

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import de.rimuru.avertly.testing.DeviceTest
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Whether Do Not Disturb lets alarms through: docs/technical/system/reliability.md#self-test. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DoNotDisturbTest : DeviceTest() {
    @Inject lateinit var selfTest: SelfTest

    private fun alarmSound() = runBlocking {
        selfTest.checks().single { it.name == SelfTest.ALARM_SOUND }.ok
    }

    @After
    fun doNotDisturbOff() {
        shell("cmd notification set_dnd off")
    }

    @Test
    fun doNotDisturbAsUsualLetsAlarmsThroughTotalSilenceDoesNot() {
        // Android applies the mode a moment later
        shell("cmd notification set_dnd priority")
        waitFor("Do Not Disturb") { alarmSound() }
        shell("cmd notification set_dnd none")
        waitFor("Total silence") { !alarmSound() }
        shell("cmd notification set_dnd off")
        waitFor("Do Not Disturb off") { alarmSound() }
    }
}
