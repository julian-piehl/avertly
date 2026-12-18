package de.rimuru.avertly.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.data.state.PushLog
import de.rimuru.avertly.data.state.PushStateStore
import de.rimuru.avertly.devtools.DevTools
import de.rimuru.avertly.di.ApplicationScope
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.domain.push.PushDecision
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.domain.push.logLine
import de.rimuru.avertly.domain.setup.PairingCodes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Receives broadcasts from the Companion app, see docs/technical/protocol.md. */
class PushReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun handler(): PushHandler

        fun controller(): AlarmController

        fun pairingCodes(): PairingCodes

        fun pushLog(): PushLog

        fun selfTestWork(): SelfTestWork

        fun soundWork(): SoundWork

        fun clock(): Clock

        fun pushState(): PushStateStore

        fun devTools(): DevTools

        @ApplicationScope fun scope(): CoroutineScope
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val deps = EntryPointAccessors.fromApplication(context, Dependencies::class.java)
        val extras = EXTRAS.associateWith { intent.getStringExtra(it) }
        val pending = goAsync()
        val received = SystemClock.elapsedRealtime()
        deps.scope().launch {
            try {
                var message: String? = null
                val dev = deps.devTools()
                val decision =
                    deps
                        .handler()
                        .handle(
                            extras,
                            decrypted = { if (BuildConfig.DEV_APP) message = it },
                            lateSeconds = if (BuildConfig.DEV_APP) dev.pushLateSeconds else 0,
                        )
                if (BuildConfig.DEV_APP) dev.push(received, decision, message)
                // Never log message contents
                deps.pushLog().add(deps.clock().now(), decision)
                Log.i(TAG, "Push: ${decision.logLine()}")
                if (decision is PushDecision.PairingCode) deps.pairingCodes().deliver(decision.code)
                val unknownKey = decision is PushDecision.Ignore && decision.unknownKey
                if (
                    decision is PushDecision.KeyRotation ||
                        (unknownKey && deps.pushState().allowKeyCheck(deps.clock().now()))
                )
                    deps.selfTestWork().checkKey()
                if (decision is PushDecision.SoundsChanged) deps.soundWork().sync()
                if (decision is PushDecision.Check) deps.selfTestWork().answer(decision.checkId)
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
