package de.rimuru.avertly.domain.setup

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Pairing codes from decrypted pushes, handed to the running setup; kept in memory only. */
@Singleton
class PairingCodes @Inject constructor() {
    private val codes =
        MutableSharedFlow<String>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val received: SharedFlow<String> = codes

    /** Drops a code from an earlier request; call before requesting a new one. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun reset() = codes.resetReplayCache()

    fun deliver(code: String) {
        codes.tryEmit(code)
    }
}
