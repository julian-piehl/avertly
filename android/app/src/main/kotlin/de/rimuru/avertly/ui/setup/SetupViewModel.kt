package de.rimuru.avertly.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.attempt
import de.rimuru.avertly.data.alarms.AlarmTester
import de.rimuru.avertly.data.alarms.TestState
import de.rimuru.avertly.data.auth.LoginCoordinator
import de.rimuru.avertly.data.auth.LoginResult
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.installation.SetupError
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.data.server.ConnectionTest
import de.rimuru.avertly.data.server.HomeMonitor
import de.rimuru.avertly.data.server.IntegrationLinks
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.data.server.ServerConfig
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.server.WifiName
import de.rimuru.avertly.domain.alarm.BuiltInSound
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.setup.PairingCodes
import de.rimuru.avertly.ui.common.AddressCheck
import de.rimuru.avertly.ui.common.AddressEntry
import de.rimuru.avertly.ui.common.AddressKind
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The setup's steps: docs/technical/system/login.md#setup-flow. */
enum class Step {
    WELCOME,
    /** Only shown while the Companion app is missing; not counted as a step. */
    COMPANION,
    SERVER,
    HOME_NETWORK,
    LOGIN,
    ADDRESSES,
    PAIRING,
    PERMISSIONS,
    TEST,
    /** Only shown after pairing while HA has no Internet address; not counted as a step. */
    WAY_BACK,
}

enum class PairingPhase {
    REGISTERING,
    FETCHING_KEY,
    SENDING_CODE,
    WAITING_FOR_CODE,
    CONFIRMING,
    DONE,
}

/** What the pairing step shows: the phase reached and, if it stopped, why. */
data class PairingState(
    val phase: PairingPhase = PairingPhase.REGISTERING,
    val error: SetupError? = null,
    val noCode: Boolean = false,
    /** Waiting for the code longer than usual; still waiting. */
    val slow: Boolean = false,
    /** Unix seconds from which "Send again" is possible. */
    val retryAt: Long = 0,
)

data class SetupUi(
    val step: Step? = null,
    val busy: Boolean = false,
    /** What is typed in the address step; kept here so going back and forth keeps it. */
    val serverInput: String = DEFAULT_SERVER,
    /**
     * The test result for [serverInput]; typing something else drops it, as it no longer applies.
     */
    val connection: ConnectionResult? = null,
    val loginError: String? = null,
    val pairing: PairingState = PairingState(),
    /** Repair mode is done; the screen returns to the main page. */
    val finished: Boolean = false,
) {
    fun editServer(input: String) =
        if (input == serverInput) this else copy(serverInput = input, connection = null)

    /** A result only counts for the input it was tested with, not one typed meanwhile. */
    fun tested(input: String, result: ConnectionResult) =
        if (input == serverInput) copy(connection = result) else this

    companion object {
        const val DEFAULT_SERVER = "http://homeassistant.local:8123"
    }
}

@HiltViewModel
class SetupViewModel
@Inject
constructor(
    private val settings: ServerSettings,
    private val connectionTest: ConnectionTest,
    private val login: LoginCoordinator,
    private val session: Session,
    private val installation: InstallationRepository,
    private val pairingCodes: PairingCodes,
    private val keys: KeyStorage,
    private val controller: AlarmController,
    private val tester: AlarmTester,
    private val home: HomeMonitor,
    private val clock: Clock,
) : ViewModel() {
    private val state = MutableStateFlow(SetupUi())
    val ui: StateFlow<SetupUi> = state.asStateFlow()

    val config: StateFlow<ServerConfig> =
        settings.config.stateIn(viewModelScope, SharingStarted.Eagerly, ServerConfig())
    val wifi: StateFlow<WifiName?> = home.wifiName

    private var pairingJob: Job? = null

    /** A single step opened from the main page to fix a problem, or null for the full setup. */
    private var repair: Step? = null

    /** Starts the setup where it stopped, or only [repairStep], which always starts fresh. */
    fun start(repairStep: Step?) {
        repair = repairStep
        viewModelScope.launch {
            if (repairStep == null) {
                state.update { it.copy(step = resumeStep()) }
            } else {
                pairingJob?.cancel()
                state.value = SetupUi(step = repairStep)
                if (repairStep == Step.PAIRING) startPairing()
                if (repairStep == Step.LOGIN) trustSetupNetwork()
            }
        }
    }

    /**
     * Login callbacks for the visible screen only: a view model of a page that was left stays alive
     * and must not take the callback meant for another one.
     */
    suspend fun receiveLogins() {
        login.callbacks.collect { viewModelScope.launch { onLoginResult(it) } }
    }

    /** The next step of the setup, or back to the main page in repair mode. */
    private fun advance(next: Step) {
        if (repair != null) state.update { it.copy(finished = true) } else go(next)
    }

    /**
     * Continues where an interrupted setup stopped, e.g. after signing out or losing the pairing.
     */
    private suspend fun resumeStep(): Step {
        val local = installation.local.first()
        return when {
            !session.signedIn.first() -> {
                val config = settings.config.first()
                when {
                    config.internalUrl == null && config.externalUrl == null -> Step.WELCOME
                    // The login over an http Internet address needs the home network or "http
                    // everywhere" first
                    config.internalUrl == null &&
                        config.externalUsesHttp &&
                        !config.hasHomeNetwork &&
                        !config.allowHttpAlways -> Step.HOME_NETWORK
                    else -> Step.LOGIN.also { viewModelScope.launch { trustSetupNetwork() } }
                }
            }
            !local.paired -> Step.PAIRING.also { startPairing() }
            else -> Step.PERMISSIONS
        }
    }

    fun go(step: Step) {
        state.update { it.copy(step = step, connection = null, loginError = null) }
        if (step == Step.PAIRING) startPairing()
    }

    /**
     * Lets setup use the local address on the network where it reaches HA right now, so setup needs
     * no home network (docs/technical/system/login.md#setup-flow). Only this view model's lifetime.
     */
    private suspend fun trustSetupNetwork() {
        val config = settings.config.first()
        val local = config.internalUrl ?: return
        if (home.isHome(config)) return
        if (connectionTest.check(local) == ConnectionResult.OK) home.trustForSetup()
    }

    /** The screen is left: setup's network no longer counts as home. */
    fun leave() = home.endSetup()

    override fun onCleared() = home.endSetup()

    /** Server step: tests the address and stores it as internal or external. */
    fun editServer(input: String) = state.update { it.editServer(input) }

    fun submitServer() {
        val tested = state.value.serverInput
        val base = AddressPolicy.normalize(tested) ?: return
        viewModelScope.launch {
            state.update { it.copy(busy = true, connection = null) }
            val result = connectionTest.check(base)
            state.update { it.copy(busy = false).tested(tested, result) }
            if (result != ConnectionResult.OK || state.value.serverInput != tested) return@launch
            settings.update { AddressPolicy.entered(base) }
            if (settings.config.first().internalUrl == base) home.trustForSetup()
            go(Step.HOME_NETWORK)
        }
    }

    fun wifiPermissionGranted() = home.wifiPermissionGranted()

    fun setHomeEthernet(on: Boolean) {
        viewModelScope.launch { settings.update { it.copy(homeEthernet = on) } }
    }

    fun setHomeVpn(on: Boolean) {
        viewModelScope.launch { settings.update { it.copy(homeVpn = on) } }
    }

    fun addHomeNetwork(ssid: String) {
        viewModelScope.launch {
            settings.update { it.copy(homeSsids = it.homeSsids + ssid.trim()) }
        }
    }

    fun removeHomeNetwork(ssid: String) {
        viewModelScope.launch { settings.update { it.copy(homeSsids = it.homeSsids - ssid) } }
    }

    /**
     * Without a home network an http Internet address needs "http everywhere", confirmed after a
     * warning.
     */
    fun continueWithoutHomeNetwork() {
        viewModelScope.launch {
            if (config.value.externalUsesHttp) {
                settings.update { it.copy(allowHttpAlways = true) }
            }
            advance(Step.LOGIN)
        }
    }

    /** @return the URL to open in a Custom Tab, or null if no address can be used right now. */
    fun loginUrl(): String? {
        val config = config.value
        // The internal address only at home, as for every other request
        val base =
            try {
                AddressPolicy.choose(config, home.isHome(config)).base
            } catch (_: NoAddress.NotConfigured) {
                return null
            } catch (_: NoAddress.HttpBlocked) {
                state.update { it.copy(loginError = HTTP_BLOCKED) }
                return null
            } catch (_: NoAddress.AwayFromHome) {
                state.update { it.copy(loginError = AWAY_FROM_HOME) }
                return null
            }
        state.update { it.copy(loginError = null) }
        return login.start(base)
    }

    private suspend fun onLoginResult(result: LoginResult) {
        when (result) {
            is LoginResult.Denied -> state.update { it.copy(loginError = result.error) }
            is LoginResult.Code -> {
                state.update { it.copy(busy = true) }
                try {
                    session.signIn(result.login, result.code)
                    syncAddresses()
                    val removedInHa = repair != null && removedInHa()
                    state.update { it.copy(busy = false) }
                    if (removedInHa) go(Step.PAIRING) else advance(Step.ADDRESSES)
                } catch (_: java.io.IOException) {
                    state.update { it.copy(busy = false, loginError = "token_exchange") }
                }
            }
        }
    }

    /**
     * Whether HA no longer knows this device as paired, e.g. it was deleted there, which also ended
     * the login: signing in again then goes on to pairing. Unknown while HA cannot be reached.
     */
    private suspend fun removedInHa() = attempt {
        installation.refresh()
    }
        .map { it?.paired != true }
        .getOrDefault(false)

    /** During the first setup the addresses step shows them; later a change waits for an OK. */
    private suspend fun syncAddresses() {
        val ha = attempt { installation.haConfig() }.getOrNull() ?: return
        val trusted = !installation.local.first().setupDone
        settings.update {
            AddressPolicy.synced(it, ha.internalUrl, ha.externalUrl, ha.locationName, trusted)
        }
    }

    /** Pairing step: register, fetch the key, request a code and confirm it once it arrives. */
    fun startPairing() {
        if (pairingJob?.isActive == true) return
        pairingJob = viewModelScope.launch {
            fun phase(p: PairingPhase) = state.update {
                it.copy(
                    pairing = it.pairing.copy(phase = p, error = null, noCode = false, slow = false)
                )
            }
            try {
                phase(PairingPhase.REGISTERING)
                val id = installation.ensureRegistered()
                if (installation.local.first().paired) {
                    keys.kid() ?: installation.fetchKey(id)
                    phase(PairingPhase.DONE)
                    delay(DONE_PAUSE_MS)
                    return@launch afterPairing()
                }
                phase(PairingPhase.FETCHING_KEY)
                installation.fetchKey(id)
                phase(PairingPhase.SENDING_CODE)
                pairingCodes.reset()
                try {
                    installation.requestPairing(id)
                } catch (e: SetupError.Api) {
                    // A code from an earlier attempt may still be on its way
                    if (e.code != "rate_limited") throw e
                }
                state.update {
                    it.copy(pairing = it.pairing.copy(retryAt = clock.now() + RESEND_AFTER))
                }
                phase(PairingPhase.WAITING_FOR_CODE)
                val code = coroutineScope {
                    val hint = launch {
                        delay(SLOW_AFTER_MS)
                        state.update { it.copy(pairing = it.pairing.copy(slow = true)) }
                    }
                    withTimeoutOrNull(CODE_TIMEOUT_MS) { pairingCodes.received.first() }
                        .also { hint.cancel() }
                }
                if (code == null) {
                    state.update { it.copy(pairing = it.pairing.copy(noCode = true)) }
                    return@launch
                }
                phase(PairingPhase.CONFIRMING)
                installation.confirmPairing(id, code)
                phase(PairingPhase.DONE)
                delay(DONE_PAUSE_MS)
                afterPairing()
            } catch (e: SetupError) {
                val retryAt = (e as? SetupError.Api)?.retryAfter?.let { clock.now() + it } ?: 0
                state.update {
                    it.copy(
                        pairing =
                            it.pairing.copy(error = e, retryAt = maxOf(it.pairing.retryAt, retryAt))
                    )
                }
            }
        }
    }

    val testState: StateFlow<TestState> = tester.state

    /** Through Home Assistant, like a real alarm; [locked] gives time to lock the device first. */
    fun testAlarm(title: String, text: String, locked: Boolean = false) {
        viewModelScope.launch { tester.run(title, text, locked) }
    }

    /** On this device only: sound and screen, without HA or a network. */
    fun testLocally(title: String, text: String) = ringTest(controller, clock, title, text)

    /** Only after pairing is Home Assistant Link known, which can be the way back too. */
    private suspend fun afterPairing() {
        if (repair == null && settings.config.first().noWayBack) go(Step.WAY_BACK)
        else advance(Step.PERMISSIONS)
    }

    private val addresses = AddressEntry(settings, connectionTest, viewModelScope)
    val addressCheck: StateFlow<AddressCheck?> = addresses.check

    fun enterAddress(kind: AddressKind, input: String) = addresses.enter(kind, input)

    fun saveCheckedAddress() = addresses.saveAnyway()

    fun cancelAddressCheck() = addresses.cancel()

    fun followHaExternal() = addresses.followHa(AddressKind.EXTERNAL)

    /** Reads HA's addresses and Home Assistant Link again, e.g. after the user set one in HA. */
    fun checkWayBack() {
        viewModelScope.launch {
            syncAddresses()
            attempt { installation.refresh() }
        }
    }

    /** HA's network settings on the address in use; null if none can be used right now. */
    fun networkSettingsUrl(): String? {
        val config = config.value
        return runCatching { AddressPolicy.choose(config, home.isHome(config)).base }
            .map(IntegrationLinks::networkSettings)
            .getOrNull()
    }

    fun finish() {
        viewModelScope.launch { installation.setSetupDone(true) }
    }

    companion object {
        const val HTTP_BLOCKED = "http_blocked"
        const val AWAY_FROM_HOME = "away_from_home"
        // The code usually arrives within seconds; HA allows a new one after 30 s
        // (PAIRING_COOLDOWN)
        private const val SLOW_AFTER_MS = 10_000L
        private const val CODE_TIMEOUT_MS = 30_000L
        private const val RESEND_AFTER = 30L
        private const val DONE_PAUSE_MS = 800L
    }
}

/** Rings locally through the same path as a received alarm. */
fun ringTest(controller: AlarmController, clock: Clock, title: String, text: String) {
    val id = Base64Url.encode(ByteArray(16).also(SecureRandom()::nextBytes))
    // The emergency path, with the calm sound HA's test alarms use too (TEST_ALARM_SOUND)
    controller.ringTest(
        AlarmContent(
            id,
            "test",
            Level.EMERGENCY,
            title,
            text,
            clock.now(),
            sound = BuiltInSound.GLASS.key,
        )
    )
}
