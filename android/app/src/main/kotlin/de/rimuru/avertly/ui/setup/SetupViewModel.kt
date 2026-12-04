package de.rimuru.avertly.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.data.keys.KeyImport
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.push.Clock
import java.security.SecureRandom
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SetupViewModel
@Inject
constructor(
    private val keys: KeyStorage,
    private val controller: AlarmController,
    private val clock: Clock,
) : ViewModel() {

    val hasKey: StateFlow<Boolean?> =
        keys.hasKey.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** @return false if [text] is not a valid key. */
    fun importKey(text: String): Boolean {
        val key = KeyImport.parse(text) ?: return false
        viewModelScope.launch { keys.save(key) }
        return true
    }

    /** Rings locally through the same path as a received alarm. */
    fun testAlarm(title: String, text: String) {
        val id = Base64Url.encode(ByteArray(16).also(SecureRandom()::nextBytes))
        controller.ring(AlarmContent(id, "test", Level.EMERGENCY, title, text, clock.now()), 0)
    }
}
