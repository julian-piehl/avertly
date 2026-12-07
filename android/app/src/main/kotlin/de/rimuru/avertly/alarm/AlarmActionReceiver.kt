package de.rimuru.avertly.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The acknowledge button in alarm notifications; not exported. */
class AlarmActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun controller(): AlarmController

        @ApplicationScope fun scope(): CoroutineScope
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_ACKNOWLEDGE) return
        val alarmId = intent.getStringExtra(EXTRA_ALARM_ID) ?: return
        val deps = EntryPointAccessors.fromApplication(context, Dependencies::class.java)
        val pending = goAsync()
        deps.scope().launch {
            try {
                deps.controller().acknowledge(alarmId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_ACKNOWLEDGE = "de.rimuru.avertly.action.ACKNOWLEDGE"
        private const val EXTRA_ALARM_ID = "alarm_id"

        fun acknowledgeIntent(context: Context, alarmId: String): Intent =
            Intent(context, AlarmActionReceiver::class.java)
                .setAction(ACTION_ACKNOWLEDGE)
                .putExtra(EXTRA_ALARM_ID, alarmId)
    }
}
