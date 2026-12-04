package de.rimuru.avertly

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import de.rimuru.avertly.alarm.AlarmNotifications
import javax.inject.Inject

@HiltAndroidApp
class AvertlyApp : Application() {
    @Inject lateinit var notifications: AlarmNotifications

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
    }
}
