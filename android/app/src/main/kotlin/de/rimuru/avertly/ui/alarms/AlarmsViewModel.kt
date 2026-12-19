package de.rimuru.avertly.ui.alarms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmHistory
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.alarm.HistoryEntry
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Active alarms for the home screen and the history of ended ones. */
@HiltViewModel
class AlarmsViewModel
@Inject
constructor(
    active: ActiveAlarms,
    history: AlarmHistory,
    private val controller: AlarmController,
) : ViewModel() {
    val activeAlarms: StateFlow<List<AlarmEntry>> =
        active.entries
            .map { it.sortedBy(AlarmPolicy::sortKey) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val historyEntries: StateFlow<List<HistoryEntry>> = history.entries

    val refreshing = MutableStateFlow(false)

    /** The last refresh did not reach HA; the history shows what this device knows. */
    val refreshFailed = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            active.load()
            history.load()
        }
    }

    fun refreshHistory() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            refreshFailed.value = controller.refreshHistory() !is AlarmCall.Done
            refreshing.value = false
        }
    }
}
