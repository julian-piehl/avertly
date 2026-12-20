package de.rimuru.avertly.data.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.api.blockingInInterceptor
import de.rimuru.avertly.di.ServerStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

@Singleton
class ServerSettings
@Inject
constructor(
    @param:ServerStore private val store: DataStore<Preferences>,
    private val notifications: AlarmNotifications,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val config: Flow<ServerConfig> = store.data.map(::decode)

    /** Applies [change]; a new address proposal from HA is announced by a notification. */
    suspend fun update(change: (ServerConfig) -> ServerConfig) {
        lateinit var before: ServerConfig
        lateinit var after: ServerConfig
        store.edit { prefs ->
            before = decode(prefs)
            after = change(before)
            prefs[CONFIG] = json.encodeToString(ServerConfig.serializer(), after)
        }
        if (after.proposed != before.proposed) notifications.addressProposal(after.proposed != null)
    }

    /** Removes the notification about waiting addresses; the proposal itself stays. */
    fun proposalSeen() = notifications.addressProposal(false)

    private fun decode(prefs: Preferences): ServerConfig =
        prefs[CONFIG]?.let { json.decodeFromJsonElement(ServerConfig.serializer(), migrated(it)) }
            ?: ServerConfig()

    /** Before 0.1: one address per slot and one "manual" for both. Remove before the release. */
    private fun migrated(stored: String): JsonObject {
        val old = json.parseToJsonElement(stored).jsonObject
        if ("internal" in old || "external" in old) return old
        val manual = old["manual"]?.jsonPrimitive?.booleanOrNull ?: false
        fun slot(key: String) = buildJsonObject {
            old[key]?.jsonPrimitive?.contentOrNull?.let { put("own", it) }
            put("manual", manual)
        }
        return JsonObject(
            old + mapOf("internal" to slot("internal_url"), "external" to slot("external_url"))
        )
    }

    suspend fun clear() {
        store.edit { it.remove(CONFIG) }
    }

    private companion object {
        val CONFIG = stringPreferencesKey("config")
    }
}

/**
 * The current Wi-Fi: name and access point. Android only reveals them with the location permission;
 * without it, or off Wi-Fi, they are null and the Wi-Fi does not count as home.
 */
@Singleton
class WifiMonitor @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val wifi = MutableStateFlow<WifiName?>(null)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    val current: StateFlow<WifiName?>
        get() {
            start()
            return wifi
        }

    @Synchronized
    fun start() {
        if (callback != null) return
        val request =
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        callback = newCallback().also { connectivity.registerNetworkCallback(request, it) }
    }

    /** Re-reads after the location permission was granted. */
    @Synchronized
    fun restart() {
        // Android allows an app only a limited number of callbacks
        callback?.let(connectivity::unregisterNetworkCallback)
        callback = null
        start()
    }

    // The constructor with flags exists from Android 12 on, which needs them for the Wi-Fi name
    private fun newCallback(): ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    wifi.value = read(caps.transportInfo as? WifiInfo)
                }

                override fun onLost(network: Network) = lost()
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    @Suppress("DEPRECATION")
                    wifi.value =
                        read(context.getSystemService(WifiManager::class.java).connectionInfo)
                }

                override fun onLost(network: Network) = lost()
            }
        }

    private fun lost() {
        wifi.value = null
    }

    private fun read(info: WifiInfo?): WifiName? {
        val ssid =
            info?.ssid?.removeSurrounding("\"")?.takeUnless { it.isEmpty() || it == UNKNOWN_SSID }
        val bssid = info?.bssid?.lowercase()?.takeUnless { it == UNKNOWN_BSSID }
        return if (ssid == null && bssid == null) null else WifiName(ssid, bssid)
    }

    private companion object {
        // WifiManager.UNKNOWN_SSID, public only from API 30 but returned with this value before
        const val UNKNOWN_SSID = "<unknown ssid>"
        // What Android reports without location access
        const val UNKNOWN_BSSID = "02:00:00:00:00:00"
    }
}

/** The address to use right now, and whether plain http to a base URL is allowed. */
interface AddressSource {
    /**
     * The addresses to try, in order ([AddressPolicy.candidates]).
     *
     * @throws NoAddress
     */
    suspend fun candidates(): List<Address>

    /** @throws NoAddress */
    suspend fun current(): Address = candidates().first()

    suspend fun httpAllowed(base: String): Boolean

    /** [address] answered after [failedBefore] did not; see [AnsweringAddress]. */
    fun answered(address: Address, failedBefore: List<Address>) {}
}

/** Which address answered last, and those tried before it in vain. */
data class Answered(val address: Address, val failed: List<String>)

/**
 * The address HA last answered on, so the app shows the one in use rather than the first one it
 * tries. Kept in memory only: after a restart the next request tells again.
 */
@Singleton
class AnsweringAddress @Inject constructor() {
    private val state = MutableStateFlow<Answered?>(null)
    val last: StateFlow<Answered?> = state

    fun record(address: Address, failedBefore: List<Address>) {
        state.value = Answered(address, failedBefore.map { it.base })
    }
}

/**
 * Runs [block] on each address in turn until one is reached, like the Companion app. Only failures
 * where the request cannot have reached HA move on, so nothing is done twice.
 */
suspend fun <T> AddressSource.firstReachable(block: suspend (Address) -> T): T {
    val addresses = candidates()
    for ((index, address) in addresses.withIndex()) {
        try {
            return block(address).also { answered(address, addresses.take(index)) }
        } catch (e: IOException) {
            if (index == addresses.lastIndex || !notReached(e)) throw e
        }
    }
    error("unreachable")
}

/** The connection failed before anything was sent: unknown host, refused, or TLS refused. */
fun notReached(e: IOException): Boolean =
    e is java.net.UnknownHostException ||
        e is java.net.ConnectException ||
        e is java.net.NoRouteToHostException ||
        e is javax.net.ssl.SSLHandshakeException ||
        e is javax.net.ssl.SSLPeerUnverifiedException ||
        (e is java.net.SocketTimeoutException && e.message.orEmpty().contains("connect"))

/**
 * Whether the device is on its home network right now, from what Android reports. During setup the
 * network on which the connection test reached HA counts too, so setup needs no home network
 * (docs/technical/system/login.md#setup-flow).
 */
@Singleton
class HomeMonitor
@Inject
constructor(private val network: NetworkMonitor, private val wifi: WifiMonitor) {
    val wifiName: StateFlow<WifiName?>
        get() = wifi.current

    /** Android's ID of the network setup reached HA on; in memory only, so a restart ends it. */
    private val setupNetwork = MutableStateFlow<String?>(null)

    fun isHome(config: ServerConfig) =
        HomeNetworks.isHome(config, network.current.value, wifi.current.value, setupNetwork.value)

    fun home(config: Flow<ServerConfig>): Flow<Boolean> =
        combine(config, network.current, wifi.current, setupNetwork, HomeNetworks::isHome)

    /** The network the device is on now counts as home until [endSetup] or another network. */
    fun trustForSetup() {
        setupNetwork.value = network.current.value?.id
    }

    fun endSetup() {
        setupNetwork.value = null
    }

    /** Re-reads the Wi-Fi after the location permission was granted. */
    fun wifiPermissionGranted() = wifi.restart()
}

@Singleton
class AddressResolver
@Inject
constructor(
    private val settings: ServerSettings,
    private val home: HomeMonitor,
    private val answering: AnsweringAddress,
) : AddressSource {
    override suspend fun candidates(): List<Address> {
        val config = settings.config.first()
        return AddressPolicy.candidates(config, home.isHome(config))
    }

    override suspend fun httpAllowed(base: String): Boolean {
        val config = settings.config.first()
        return AddressPolicy.httpAllowed(config, home.isHome(config), base)
    }

    override fun answered(address: Address, failedBefore: List<Address>) =
        answering.record(address, failedBefore)
}

/**
 * Last line of defence for docs/technical/security.md#transport: refuses every plain http request
 * the current address policy does not allow, whoever built it.
 */
class HttpPolicyInterceptor @Inject constructor(private val addresses: AddressSource) :
    Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps) {
            val base = "${url.scheme}://${url.host}:${url.port}"
            val allowed = blockingInInterceptor {
                addresses.httpAllowed(base) || addresses.httpAllowed(origin(url))
            }
            if (!allowed) throw IOException("plain http blocked: ${NoAddress.HttpBlocked.message}")
        }
        return chain.proceed(chain.request())
    }

    /** `http://host` without the default port, as entered by the user. */
    private fun origin(url: HttpUrl) =
        if (url.port == HttpUrl.defaultPort(url.scheme)) "${url.scheme}://${url.host}"
        else "${url.scheme}://${url.host}:${url.port}"
}
