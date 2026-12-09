package de.rimuru.avertly.data.server

import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class WifiMonitorTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `granting location again replaces the network callback instead of adding one`() {
        val callbacks = shadowOf(context.getSystemService(ConnectivityManager::class.java))
        val monitor = WifiMonitor(context)
        monitor.start()
        repeat(3) { monitor.restart() }
        assertEquals(1, callbacks.networkCallbacks.size)
    }
}
