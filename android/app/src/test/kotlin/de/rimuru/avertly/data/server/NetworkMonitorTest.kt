package de.rimuru.avertly.data.server

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NetworkMonitorTest {
    @Test
    fun `the current network is known right away, not only after Android reports it`() {
        assertNotNull(NetworkMonitor(ApplicationProvider.getApplicationContext()).current.value)
    }
}
