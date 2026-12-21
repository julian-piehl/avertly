package de.rimuru.avertly.devtools

import de.rimuru.avertly.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Hides the band and the alarm screen's stripes for [HIDDEN_MILLIS], so a test alarm looks as in
 * the app. Kept in memory only: a restart brings them back too, so the build is never taken for the
 * app for long. The name, the icon and the "DEV ·" notification titles stay.
 */
@Singleton
class DevMarks @Inject constructor(@ApplicationScope private val scope: CoroutineScope) {
    private val _hidden = MutableStateFlow(false)
    val hidden: StateFlow<Boolean> = _hidden.asStateFlow()
    private var shown: Job? = null

    /** Hidden from now on for [HIDDEN_MILLIS]; again while hidden starts the time anew. */
    fun hide() {
        shown?.cancel()
        _hidden.value = true
        shown = scope.launch {
            delay(HIDDEN_MILLIS)
            _hidden.value = false
        }
    }

    companion object {
        const val HIDDEN_MILLIS = 2 * 60 * 1000L
    }
}
