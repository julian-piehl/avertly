package de.rimuru.avertly.ui.home

import app.cash.turbine.test
import de.rimuru.avertly.data.server.DefaultNetwork
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** When the home screen asks HA again by itself: docs/technical/app/screens.md#home-screen. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkRefreshTest {
    private val wifi = DefaultNetwork("wifi", internet = true)
    private val mobile = DefaultNetwork("mobile", internet = true)
    private val network = MutableStateFlow<DefaultNetwork?>(null)

    @Test
    fun `Android reporting the network the app started on is no change`() = runTest {
        network.value = wifi
        network.changesWorthARefresh().test {
            network.value = wifi.copy()
            advanceTimeBy(5.seconds)
            expectNoEvents()
        }
    }

    @Test
    fun `switching networks refreshes once they settle`() = runTest {
        network.value = wifi
        network.changesWorthARefresh().test {
            network.value = null
            network.value = mobile
            network.value = wifi.copy(internet = false)
            network.value = wifi
            advanceTimeBy(0.5.seconds)
            expectNoEvents()
            assertEquals("wifi", awaitItem())
        }
    }

    @Test
    fun `internet coming back refreshes, losing it does not`() = runTest {
        network.value = wifi
        network.changesWorthARefresh().test {
            network.value = wifi.copy(internet = false)
            advanceTimeBy(5.seconds)
            expectNoEvents()
            network.value = wifi
            assertEquals("wifi", awaitItem())
        }
    }

    @Test
    fun `another address to try refreshes, the same one does not`() = runTest {
        // Unlike a StateFlow, passes equal values on, as settings saves do
        val addresses = MutableSharedFlow<List<String>>(replay = 1)
        addresses.emit(listOf("http://10.0.0.2:8123"))
        addresses.addressChanges().test {
            addresses.emit(listOf("http://10.0.0.2:8123"))
            expectNoEvents()
            addresses.emit(listOf("http://10.0.0.99:8123"))
            assertEquals(listOf("http://10.0.0.99:8123"), awaitItem())
        }
    }

    @Test
    fun `no address left is no reason to ask, one again is`() = runTest {
        val addresses = MutableStateFlow(listOf("http://10.0.0.2:8123"))
        addresses.addressChanges().test {
            addresses.value = emptyList()
            expectNoEvents()
            addresses.value = listOf("http://10.0.0.2:8123")
            assertEquals(listOf("http://10.0.0.2:8123"), awaitItem())
        }
    }
}
