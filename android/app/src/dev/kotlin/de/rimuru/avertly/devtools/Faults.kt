package de.rimuru.avertly.devtools

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.R
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What can be made to go wrong on purpose, to test the fallbacks. */
enum class Fault(@param:StringRes val title: Int, @param:StringRes val detail: Int) {
    UNREACHABLE(R.string.fault_unreachable, R.string.fault_unreachable_detail),
    SLOW(R.string.fault_slow, R.string.fault_slow_detail),
    STATUS_FAILS(R.string.fault_status_fails, R.string.fault_status_fails_detail),
    PUSH_LATE_MINUTES(R.string.fault_push_late_minutes, R.string.fault_push_late_minutes_detail),
    PUSH_LATE_HOURS(R.string.fault_push_late_hours, R.string.fault_push_late_hours_detail),
}

/**
 * The faults switched on. They stay on, across restarts too, until switched off: the band shows how
 * many are on, so none is forgotten.
 */
@Singleton
class Faults @Inject constructor(@param:ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences(DEV_TOOLS_PREFS, Context.MODE_PRIVATE)
    private val state =
        MutableStateFlow(
            prefs
                .getStringSet(ON, emptySet())
                .orEmpty()
                .mapNotNull { name -> Fault.entries.find { it.name == name } }
                .toSet()
        )
    private val revokeLogin = AtomicBoolean(false)

    val on: StateFlow<Set<Fault>> = state.asStateFlow()

    operator fun contains(fault: Fault) = fault in state.value

    fun set(fault: Fault, on: Boolean) = save(if (on) state.value + fault else state.value - fault)

    fun allOff() = save(emptySet())

    /** The next token refresh fails as if the login was revoked in HA; once. */
    fun revokeLoginOnce() = revokeLogin.set(true)

    fun takeRevokedLogin() = revokeLogin.getAndSet(false)

    private fun save(faults: Set<Fault>) {
        state.value = faults
        prefs.edit { putStringSet(ON, faults.map { it.name }.toSet()) }
    }

    private companion object {
        const val ON = "faults_on"
    }
}

/** The dev tools' settings, shared by faults and appearance, each with its own keys. */
internal const val DEV_TOOLS_PREFS = "dev_tools"
