package de.rimuru.avertly.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.attempt
import de.rimuru.avertly.data.LocalData
import de.rimuru.avertly.data.alarms.AlarmTester
import de.rimuru.avertly.data.alarms.TestState
import de.rimuru.avertly.data.api.HaConfig
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.installation.LocalInstallation
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.installation.VersionCheck
import de.rimuru.avertly.data.keys.KeyInfo
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.Installation
import de.rimuru.avertly.data.report.Crash
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.Answered
import de.rimuru.avertly.data.server.AnsweringAddress
import de.rimuru.avertly.data.server.ConnectionTest
import de.rimuru.avertly.data.server.DefaultNetwork
import de.rimuru.avertly.data.server.HaAddresses
import de.rimuru.avertly.data.server.HomeMonitor
import de.rimuru.avertly.data.server.NetworkMonitor
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.server.WifiName
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.versions.Compatibility
import de.rimuru.avertly.ui.common.AddressCheck
import de.rimuru.avertly.ui.common.AddressEntry
import de.rimuru.avertly.ui.common.AddressKind
import de.rimuru.avertly.ui.setup.ringTest
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The address in use right now, or why there is none. */
sealed interface AddressChoice {
    /** [failed]: addresses tried first that did not answer. */
    data class Using(val address: Address, val failed: List<String> = emptyList()) : AddressChoice

    data class None(val reason: NoAddress) : AddressChoice
}

/**
 * The address in use: the one HA last answered on while it is still one to try, else the first to
 * try. Without this, a local address that stopped answering would be shown while the Internet one
 * does the work.
 */
internal fun addressChoice(
    config: ServerConfig,
    home: Boolean,
    answered: Answered?,
): AddressChoice =
    try {
        val candidates = AddressPolicy.candidates(config, home)
        val used = candidates.firstOrNull { it.base == answered?.address?.base }
        if (used == null || answered == null) {
            AddressChoice.Using(candidates.first())
        } else {
            val before = candidates.takeWhile { it != used }.map { it.base }
            AddressChoice.Using(used, before.filter { it in answered.failed })
        }
    } catch (e: NoAddress) {
        AddressChoice.None(e)
    }

enum class SignOutState {
    IDLE,
    WORKING,
    /** HA could not be reached, so the device is still there. */
    NOT_REMOVED,
}

/**
 * Result of asking HA about the installation. While checking or when HA cannot be reached,
 * [installation] is HA's last answer, so names stay visible; only HA's answer decides [paired].
 */
data class RemoteState(
    val checking: Boolean = true,
    val installation: Installation? = null,
    val error: SetupError? = null,
    /** HA answered and knows no installation of this app (anymore). */
    val unknown: Boolean = false,
) {
    val paired: Boolean?
        get() = if (checking || error != null) null else installation?.paired ?: false

    /** No connection: alarms still arrive by push, only acknowledgements wait. */
    val offline: Boolean
        get() = error is SetupError.Network
}

@HiltViewModel
class HomeViewModel
@Inject
constructor(
    private val settings: ServerSettings,
    private val home: HomeMonitor,
    private val network: NetworkMonitor,
    private val session: Session,
    private val installation: InstallationRepository,
    private val keys: KeyStorage,
    private val controller: AlarmController,
    private val tester: AlarmTester,
    private val clock: Clock,
    private val connectionTest: ConnectionTest,
    answering: AnsweringAddress,
    private val localData: LocalData,
    private val crashes: Crashes,
    private val versions: VersionCheck,
) : ViewModel() {
    private val started = SharingStarted.WhileSubscribed(5_000)

    val config: StateFlow<ServerConfig> =
        settings.config.stateIn(viewModelScope, started, ServerConfig())
    val wifi: StateFlow<WifiName?> = home.wifiName
    val currentNetwork: StateFlow<DefaultNetwork?> = network.current
    val signedIn: StateFlow<Boolean?> = session.signedIn.stateIn(viewModelScope, started, null)
    val local: StateFlow<LocalInstallation?> =
        installation.local.stateIn(viewModelScope, started, null)

    val choice: StateFlow<AddressChoice?> =
        combine(settings.config, home.home(settings.config), answering.last, ::addressChoice)
            .stateIn(viewModelScope, started, null)

    val remote = MutableStateFlow(RemoteState())

    /**
     * HA has not answered for [UNREACHABLE_WARN_AFTER] seconds: then it is a problem. Turns on when
     * the time passes, also while the screen stays open.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val longUnreachable: StateFlow<Boolean> =
        installation.lastContact
            .flatMapLatest { last ->
                flow {
                    if (last == null) return@flow emit(false)
                    val left = last + UNREACHABLE_WARN_AFTER - clock.now()
                    if (left >= 0) {
                        emit(false)
                        delay((left + 1) * 1000)
                    }
                    emit(true)
                }
            }
            .stateIn(viewModelScope, started, false)
    val compatibility: StateFlow<Compatibility> =
        versions.compatibility.stateIn(viewModelScope, started, Compatibility.COMPATIBLE)

    /** A crash not yet noted, for the card that asks to report it. */
    val crash: StateFlow<Crash?> = crashes.unseen

    fun closeCrash() {
        viewModelScope.launch { crashes.markSeen() }
    }

    /** HA's newer version, for the update card; null without one or once closed. */
    val update: StateFlow<String?> = versions.update.stateIn(viewModelScope, started, null)

    fun closeUpdate() {
        viewModelScope.launch { versions.closeUpdate() }
    }

    val haAddresses = MutableStateFlow<HaConfig?>(null)
    val key: StateFlow<KeyInfo?> = keys.info.stateIn(viewModelScope, started, null)

    /** The profile picture, in memory only; loaded again only when HA names another one. */
    val picture = MutableStateFlow<android.graphics.Bitmap?>(null)
    private var picturePath: String? = null

    init {
        // The first check runs when the screen resumes (HomeScreen)
        // Another address entered or reverted, the http choice, the home network, location access
        // back: check with HA again instead of showing an answer from another address
        viewModelScope.launch {
            combine(settings.config, home.home(settings.config)) { config, isHome ->
                    try {
                        AddressPolicy.candidates(config, isHome).map { it.base }
                    } catch (_: NoAddress) {
                        emptyList()
                    }
                }
                .addressChanges()
                .collect { refresh() }
        }
        viewModelScope.launch { network.current.changesWorthARefresh().collect { refresh() } }
    }

    /** Whether the device has internet, which alarms need; null while unknown. */
    val internet: StateFlow<Boolean?> =
        network.current.map { it?.internet ?: false }.stateIn(viewModelScope, started, null)

    private var refreshing: Job? = null

    /**
     * Asks HA for the pairing state and its addresses, following them unless changed manually; a
     * new check replaces one still running.
     */
    fun refresh() {
        refreshing?.cancel()
        refreshing = viewModelScope.launch {
            if (!session.signedIn.first()) {
                remote.value = RemoteState(checking = false)
                return@launch
            }
            val lastKnown = installation.lastKnown()
            remote.value = RemoteState(installation = lastKnown)
            remote.value =
                try {
                    installation.refresh().let {
                        val path = it?.userPicture
                        if (path != picturePath || picture.value == null) {
                            picture.value = path?.let { p -> installation.picture(p) }
                            picturePath = path
                        }
                        RemoteState(checking = false, installation = it, unknown = it == null)
                    }
                } catch (e: SetupError) {
                    RemoteState(checking = false, installation = lastKnown, error = e)
                }
            attempt { installation.haConfig() }
                .onSuccess { ha ->
                    haAddresses.value = ha
                    settings.update {
                        AddressPolicy.synced(
                            it,
                            ha.internalUrl,
                            ha.externalUrl,
                            ha.locationName,
                            trusted = false,
                        )
                    }
                }
        }
    }

    private val closedProposal = MutableStateFlow<HaAddresses?>(null)

    /**
     * The address proposal to show as a sheet: a new one opens by itself, a closed one on request.
     */
    val shownProposal: StateFlow<HaAddresses?> =
        combine(config, closedProposal) { config, closed ->
                config.proposed?.takeIf { it != closed }
            }
            .stateIn(viewModelScope, started, null)

    /** Closes the sheet without deciding; the status card and the Connection page still show it. */
    fun closeAddressProposal(proposal: HaAddresses) {
        closedProposal.value = proposal
        settings.proposalSeen()
    }

    fun openAddressProposal() {
        closedProposal.value = null
    }

    fun acceptAddresses() {
        viewModelScope.launch { settings.update(AddressPolicy::accept) }
    }

    fun declineAddresses() {
        viewModelScope.launch { settings.update(AddressPolicy::decline) }
    }

    private val addresses = AddressEntry(settings, connectionTest, viewModelScope)
    val addressCheck: StateFlow<AddressCheck?> = addresses.check

    fun enterAddress(kind: AddressKind, input: String) = addresses.enter(kind, input)

    fun saveCheckedAddress() = addresses.saveAnyway()

    fun cancelAddressCheck() = addresses.cancel()

    fun followHaInternal() = addresses.followHa(AddressKind.INTERNAL)

    fun followHaExternal() = addresses.followHa(AddressKind.EXTERNAL)

    fun addHomeNetwork(ssid: String) {
        viewModelScope.launch {
            settings.update { it.copy(homeSsids = it.homeSsids + ssid.trim()) }
        }
    }

    fun removeHomeNetwork(ssid: String) {
        viewModelScope.launch { settings.update { it.copy(homeSsids = it.homeSsids - ssid) } }
    }

    fun setCompanionServerName(name: String) {
        viewModelScope.launch {
            settings.update {
                it.copy(companionServerName = name.trim().takeIf(String::isNotEmpty))
            }
        }
    }

    fun setAllowHttpAlways(allow: Boolean) {
        viewModelScope.launch { settings.update { it.copy(allowHttpAlways = allow) } }
    }

    fun wifiPermissionGranted() = home.wifiPermissionGranted()

    fun setHomeEthernet(on: Boolean) {
        viewModelScope.launch { settings.update { it.copy(homeEthernet = on) } }
    }

    fun setHomeVpn(on: Boolean) {
        viewModelScope.launch { settings.update { it.copy(homeVpn = on) } }
    }

    private val _signOut = MutableStateFlow(SignOutState.IDLE)
    val signOutState: StateFlow<SignOutState> = _signOut

    /**
     * Removes the device in HA first, so HA stops sending it alarms; if HA cannot be reached, asks
     * again, and [anyway] then signs out without it. Then revokes the login and forgets everything
     * Avertly keeps on the device.
     */
    fun signOut(anyway: Boolean = false) {
        if (_signOut.value == SignOutState.WORKING) return
        viewModelScope.launch {
            _signOut.value = SignOutState.WORKING
            try {
                if (!anyway && !installation.removeInHa()) {
                    _signOut.value = SignOutState.NOT_REMOVED
                    return@launch
                }
                // Not stopped halfway when the screen is left
                withContext(NonCancellable) { localData.forget() }
            } finally {
                if (_signOut.value == SignOutState.WORKING) _signOut.value = SignOutState.IDLE
            }
        }
    }

    fun cancelSignOut() {
        if (_signOut.value != SignOutState.WORKING) _signOut.value = SignOutState.IDLE
    }

    val testState: StateFlow<TestState> = tester.state

    /** Through Home Assistant, like a real alarm; [locked] gives time to lock the device first. */
    fun testAlarm(title: String, text: String, locked: Boolean = false) {
        viewModelScope.launch { tester.run(title, text, locked) }
    }

    /** On this device only: sound and screen, without HA or a network. */
    fun testLocally(title: String, text: String) = ringTest(controller, clock, title, text)

    /** Unix seconds the access token expires; never the token itself. */
    val accessTokenExpiresAt: StateFlow<Long?> = session.accessTokenExpiresAt
}

/** Like HA's "not reporting" limit for devices (NOT_REPORTING_AFTER in the integration). */
private const val UNREACHABLE_WARN_AFTER = 48 * 3600L

/** Android reports several changes when switching networks; check once they settle. */
private const val NETWORK_SETTLE_MS = 1_000L

/**
 * The addresses to try changed: HA's last answer came through others. None left is no reason to
 * ask, the status says so by itself.
 */
internal fun Flow<List<String>>.addressChanges(): Flow<List<String>> =
    distinctUntilChanged().drop(1).filter { it.isNotEmpty() }

/**
 * Another network with internet, or internet back: the old answer from HA may no longer hold. The
 * network the app starts on is no change; the screen checks when it opens anyway.
 */
@OptIn(FlowPreview::class)
internal fun Flow<DefaultNetwork?>.changesWorthARefresh(): Flow<String> = map {
    it?.takeIf { network -> network.internet }?.id
}
    .distinctUntilChanged()
    .drop(1)
    .filterNotNull()
    .debounce(NETWORK_SETTLE_MS)
