package de.rimuru.avertly.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.PushHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Receives broadcasts from the Companion app, see docs/technical/protocol.md. */
class PushReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun handler(): PushHandler

        fun controller(): AlarmController

        @ApplicationScope fun scope(): CoroutineScope
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val deps = EntryPointAccessors.fromApplication(context, Dependencies::class.java)
        val extras = EXTRAS.associateWith { intent.getStringExtra(it) }
        val pending = goAsync()
        deps.scope().launch {
            try {
                val decision = deps.handler().handle(extras)
                // Never log message contents
                if (decision is PushDecision.Ignore) Log.i(TAG, "Ignored push: ${decision.reason}")
                deps.controller().apply(decision)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val ACTION = "de.rimuru.avertly.action.PUSH"
        const val TAG = "PushReceiver"
        val EXTRAS = listOf("v", "kid", "p")
    }
}
