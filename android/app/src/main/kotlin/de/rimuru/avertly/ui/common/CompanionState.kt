package de.rimuru.avertly.ui.common

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.rimuru.avertly.data.server.CompanionApp

/**
 * Whether the Companion app is force-stopped; checked again whenever this app returns to the
 * foreground, e.g. after opening the Companion app.
 */
@Composable
fun rememberCompanionStopped(): Boolean {
    val context = LocalContext.current
    var stopped by remember { mutableStateOf(CompanionApp.stopped(context)) }
    LifecycleResumeEffect(Unit) {
        stopped = CompanionApp.stopped(context)
        onPauseOrDispose {}
    }
    return stopped
}

/**
 * The installed Companion app's package, or null; follows installs and removals right away, also
 * while the app is in the foreground.
 */
@Composable
fun rememberCompanionPackage(): String? {
    val context = LocalContext.current
    var installed by remember { mutableStateOf(CompanionApp.installedPackage(context)) }
    LifecycleResumeEffect(Unit) {
        installed = CompanionApp.installedPackage(context)
        onPauseOrDispose {}
    }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    installed = CompanionApp.installedPackage(context)
                }
            }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        // System broadcasts still arrive at a receiver that is not exported
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return installed
}
