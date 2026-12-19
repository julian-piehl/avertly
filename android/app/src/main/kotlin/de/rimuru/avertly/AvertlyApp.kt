package de.rimuru.avertly

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.alarms.AlarmWork
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.data.report.CrashRecorder
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.report.ReportLog
import de.rimuru.avertly.data.server.DefaultNetwork
import de.rimuru.avertly.data.server.NetworkMonitor
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class AvertlyApp : Application(), Configuration.Provider {
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    @Inject lateinit var selfTest: SelfTestWork
    @Inject lateinit var soundWork: SoundWork
    @Inject lateinit var reportLog: ReportLog
    @Inject lateinit var crashes: Crashes
    @Inject lateinit var network: NetworkMonitor
    @Inject lateinit var alarmWork: AlarmWork

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        // First, so it also records a crash while starting
        CrashRecorder.install(this)
        super.onCreate()
        AppLog.attach(reportLog)
        AppLog.event("app", "started ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        scope.launch { crashes.check() }
        notifications.createChannels()
        // Active alarms survive the process; ringing and notifications come back with it
        scope.launch { controller.restore() }
        selfTest.schedule()
        // Own sounds that changed while no push came through
        soundWork.sync()
        retryOnNewNetwork()
    }

    /**
     * Another network, e.g. the home Wi-Fi, may reach HA where the last did not: what waits for HA
     * goes at once, while the process runs.
     */
    private fun retryOnNewNetwork() {
        scope.launch {
            network.current
                .map { it?.takeIf(DefaultNetwork::internet)?.id }
                .distinctUntilChanged()
                // The network at the start is no change
                .drop(1)
                .filterNotNull()
                .collect { alarmWork.retryWaiting() }
        }
    }
}
