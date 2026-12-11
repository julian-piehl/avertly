package de.rimuru.avertly

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class AvertlyApp : Application(), Configuration.Provider {
    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var controller: AlarmController
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    @Inject lateinit var selfTest: SelfTestWork
    @Inject lateinit var soundWork: SoundWork

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        // Active alarms survive the process; ringing and notifications come back with it
        scope.launch { controller.restore() }
        selfTest.schedule()
        // Own sounds that changed while no push came through
        soundWork.sync()
    }
}
