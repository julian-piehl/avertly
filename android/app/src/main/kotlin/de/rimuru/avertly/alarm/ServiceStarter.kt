package de.rimuru.avertly.alarm

import android.content.Context
import androidx.core.content.ContextCompat
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Asks Android to start [AlarmService]. */
fun interface ServiceStarter {
    /** False if Android refuses, e.g. from the background without an exemption. */
    fun startRinging(): Boolean
}

class AndroidServiceStarter
@Inject
constructor(@param:ApplicationContext private val context: Context) : ServiceStarter {
    override fun startRinging(): Boolean =
        try {
            ContextCompat.startForegroundService(context, AlarmService.intent(context))
            true
        } catch (_: IllegalStateException) {
            // Includes ForegroundServiceStartNotAllowedException
            false
        }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ServiceModule {
    @Binds abstract fun serviceStarter(starter: AndroidServiceStarter): ServiceStarter
}
