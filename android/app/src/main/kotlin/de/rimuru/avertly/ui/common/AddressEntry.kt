package de.rimuru.avertly.ui.common

import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.ConnectionResult
import de.rimuru.avertly.data.server.ConnectionTest
import de.rimuru.avertly.data.server.ServerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class AddressKind {
    INTERNAL,
    EXTERNAL,
}

/** An address being checked before it is saved; [result] once the check failed. */
data class AddressCheck(
    val kind: AddressKind,
    val url: String,
    val result: ConnectionResult? = null,
)

/**
 * Addresses entered by hand, in the settings and during setup: saved once HA with Avertly answers
 * there; otherwise [check] says why, and [saveAnyway] saves it. Clearing needs no check. A saved
 * address stops following HA until [followHa].
 */
class AddressEntry(
    private val settings: ServerSettings,
    private val connectionTest: ConnectionTest,
    private val scope: CoroutineScope,
) {
    private val _check = MutableStateFlow<AddressCheck?>(null)
    val check: StateFlow<AddressCheck?> = _check.asStateFlow()

    fun enter(kind: AddressKind, input: String) {
        val base = AddressPolicy.normalize(input)
        if (base == null) {
            save(kind, null)
            return
        }
        val check = AddressCheck(kind, base)
        _check.value = check
        scope.launch {
            val result = connectionTest.check(base)
            // Cancelled or replaced meanwhile
            if (_check.value != check) return@launch
            if (result == ConnectionResult.OK) {
                save(kind, base)
                _check.value = null
            } else {
                _check.value = check.copy(result = result)
            }
        }
    }

    fun saveAnyway() {
        val check = _check.value ?: return
        save(check.kind, check.url)
        _check.value = null
    }

    fun cancel() {
        _check.value = null
    }

    fun followHa(kind: AddressKind) {
        scope.launch {
            settings.update {
                when (kind) {
                    AddressKind.INTERNAL -> it.copy(internal = AddressPolicy.followHa(it.internal))
                    AddressKind.EXTERNAL -> it.copy(external = AddressPolicy.followHa(it.external))
                }
            }
        }
    }

    private fun save(kind: AddressKind, url: String?) {
        scope.launch {
            settings.update {
                when (kind) {
                    AddressKind.INTERNAL ->
                        it.copy(internal = AddressPolicy.setManually(it.internal, url))
                    AddressKind.EXTERNAL ->
                        it.copy(external = AddressPolicy.setManually(it.external, url))
                }
            }
        }
    }
}
