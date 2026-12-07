package de.rimuru.avertly.ui.alarm

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The alarm screen's pages and actions; actions run in the app scope so they outlive the screen.
 */
@HiltViewModel
class AlarmViewModel
@Inject
constructor(
    savedState: SavedStateHandle,
    private val alarms: ActiveAlarms,
    private val controller: AlarmController,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    /** An acknowledged alarm opened from its notification; others leave once acknowledged. */
    private val review =
        MutableStateFlow(
            savedState.get<String>(AlarmActivity.EXTRA_ALARM_ID)?.takeIf {
                savedState.get<Boolean>(AlarmActivity.EXTRA_REVIEW) == true
            }
        )
    private val loaded = MutableStateFlow(false)

    /** Null until the stored alarms are loaded. */
    val pages: StateFlow<List<AlarmEntry>?> =
        combine(alarms.entries, review, loaded) { entries, reviewId, isLoaded ->
                if (!isLoaded) null else pages(entries, reviewId)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            alarms.load()
            loaded.value = true
        }
    }

    fun focus(alarmId: String?, review: Boolean) {
        this.review.value = alarmId?.takeIf { review }
    }

    fun acknowledge(alarmId: String) = appScope.launch { controller.acknowledge(alarmId) }

    fun acknowledgeAll() = appScope.launch { controller.acknowledgeAll() }

    fun endForEveryone(alarmId: String) = appScope.launch { controller.endForEveryone(alarmId) }

    fun displayed(alarmId: String) = appScope.launch { controller.displayed(alarmId) }

    /** Refreshes the details while the screen is visible; HA sends no updates (yet). */
    suspend fun refreshWhileVisible() {
        while (true) {
            pages.value?.forEach { controller.refresh(it.alarmId) }
            delay(REFRESH_MILLIS)
        }
    }

    companion object {
        const val REFRESH_MILLIS = 15_000L

        /** Unacknowledged alarms in screen order, plus the reviewed one if acknowledged. */
        fun pages(entries: List<AlarmEntry>, reviewId: String?): List<AlarmEntry> {
            val shown = AlarmPolicy.shown(entries)
            val reviewed = entries.find { it.alarmId == reviewId && it.acknowledged }
            return shown + listOfNotNull(reviewed)
        }
    }
}
