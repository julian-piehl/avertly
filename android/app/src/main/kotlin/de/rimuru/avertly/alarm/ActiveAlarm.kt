package de.rimuru.avertly.alarm

import de.rimuru.avertly.data.protocol.AlarmContent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class ActiveAlarm(val alarm: AlarmContent, val delaySeconds: Long)

/** The alarm currently ringing; the prototype rings one alarm at a time, a new one replaces it. */
@Singleton
class ActiveAlarmState @Inject constructor() {
    private val state = MutableStateFlow<ActiveAlarm?>(null)
    val current: StateFlow<ActiveAlarm?> = state

    fun set(alarm: ActiveAlarm?) {
        state.value = alarm
    }
}
