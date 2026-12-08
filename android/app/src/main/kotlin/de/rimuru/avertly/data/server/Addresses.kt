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
import de.rimuru.avertly.di.ServerStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

@Singleton
class ServerSettings
@Inject
constructor(@param:ServerStore private val store: DataStore<Preferences>) {
    private val json = Json { ignoreUnknownKeys = true }

    val config: Flow<ServerConfig> =
        store.data.map { prefs ->
            prefs[CONFIG]?.let { json.decodeFromString(ServerConfig.serializer(), it) }
                ?: ServerConfig()
        }

    suspend fun update(change: (ServerConfig) -> ServerConfig) {
        store.edit { prefs ->
            val current =
                prefs[CONFIG]?.let { json.decodeFromString(ServerConfig.serializer(), it) }
                    ?: ServerConfig()
            prefs[CONFIG] = json.encodeToString(ServerConfig.serializer(), change(current))
        }
    }

    suspend fun clear() {
        store.edit { it.remove(CONFIG) }
    }

    private companion object {
        val CONFIG = stringPreferencesKey("config")
    }
}

/**
 * The current Wi-Fi name. Android only reveals it with the location permission; without it, or off
 * Wi-Fi, it is null and the phone counts as away from home.
 */
@Singleton
class WifiMonitor @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val ssid = MutableStateFlow<String?>(null)
    private var registered = false

    val current: StateFlow<String?>
        get() {
            start()
            return ssid
        }

    @Synchronized
    fun start() {
        if (registered) return
        registered = true
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val request =
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val callback =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        caps: NetworkCapabilities,
                    ) {
                        ssid.value = clean((caps.transportInfo as? WifiInfo)?.ssid)
                    }

                    override fun onLost(network: Network) {
                        ssid.value = null
                    }
                }
            } else {
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        caps: NetworkCapabilities,
                    ) {
                        @Suppress("DEPRECATION")
                        ssid.value =
                            clean(
                                context
                                    .getSystemService(WifiManager::class.java)
                                    .connectionInfo
                                    ?.ssid
                            )
                    }

                    override fun onLost(network: Network) {
                        ssid.value = null
                    }
                }
            }
        connectivity.registerNetworkCallback(request, callback)
    }

    /** Re-reads after the location permission was granted. */
    @Synchronized
    fun restart() {
        registered = false
        start()
    }

    private fun clean(raw: String?): String? =
        raw?.removeSurrounding("\"")?.takeUnless { it.isEmpty() || it == UNKNOWN_SSID }

    private companion object {
        // WifiManager.UNKNOWN_SSID, public only from API 30 but returned with this value before
        const val UNKNOWN_SSID = "<unknown ssid>"
    }
}

/** The address to use right now, and whether plain http to a base URL is allowed. */
interface AddressSource {
    /** @throws NoAddress */
    suspend fun current(): Address

    suspend fun httpAllowed(base: String): Boolean
}

@Singleton
class AddressResolver
@Inject
constructor(private val settings: ServerSettings, private val wifi: WifiMonitor) : AddressSource {
    override suspend fun current(): Address =
        AddressPolicy.choose(settings.config.first(), wifi.current.value)

    override suspend fun httpAllowed(base: String): Boolean =
        AddressPolicy.httpAllowed(settings.config.first(), wifi.current.value, base)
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
            val allowed = runBlocking {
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
