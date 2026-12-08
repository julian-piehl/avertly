package de.rimuru.avertly.data.health

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Android announces some changes that break alarms: notifications or a channel turned off, the
 * Companion app removed. The self-test then runs at once instead of at its next daily run.
 */
@AndroidEntryPoint
class SelfTestReceiver : BroadcastReceiver() {
    @Inject lateinit var selfTest: SelfTest
    @Inject lateinit var work: SelfTestWork
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED &&
                intent.data?.schemeSpecificPart !in CompanionApp.PACKAGES
        ) {
            return
        }
        val pending = goAsync()
        scope.launch {
            try {
                selfTest.check()
            } finally {
                pending.finish()
            }
        }
        work.now()
    }
}
