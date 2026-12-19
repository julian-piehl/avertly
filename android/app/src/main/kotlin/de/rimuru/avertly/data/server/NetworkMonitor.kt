package de.rimuru.avertly.data.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The network the device uses right now, with what it runs over; null without any. */
data class DefaultNetwork(
    val id: String,
    val internet: Boolean,
    val wifi: Boolean = false,
    val ethernet: Boolean = false,
    /** A VPN; Android does not tell which one. */
    val vpn: Boolean = false,
)

/**
 * Follows Android's default network: switching networks (e.g. mobile data to Wi-Fi) changes [id],
 * and [DefaultNetwork.internet] says whether Android verified internet access on it, which alarms
 * need since they come by push.
 */
@Singleton
class NetworkMonitor @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val network = MutableStateFlow<DefaultNetwork?>(null)
    private var registered = false

    val current: StateFlow<DefaultNetwork?>
        get() {
            start()
            return network
        }

    @Synchronized
    private fun start() {
        if (registered) return
        registered = true
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        // Known right away, so the first report of the same network is no change
        network.value =
            connectivity.activeNetwork?.let { active ->
                connectivity.getNetworkCapabilities(active)?.let { of(active, it) }
            }
        connectivity.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    this@NetworkMonitor.network.value = of(network, caps)
                }

                override fun onLost(network: Network) {
                    this@NetworkMonitor.network.value = null
                }
            }
        )
    }

    private fun of(network: Network, caps: NetworkCapabilities) =
        DefaultNetwork(
            network.toString(),
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
        )
}
