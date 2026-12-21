package de.rimuru.avertly.devtools

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.domain.push.PushDecision
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor

/**
 * Where the development build's tools hook in. Its implementation lives in `src/dev`, compiled into
 * the development build alone; the app gets the one in `src/app`, which does nothing. Call sites
 * check `BuildConfig.DEV_APP` (docs/technical/development/dev-app.md#dev-tools).
 */
interface DevTools {
    /** How many tools change the app's behavior right now, e.g. faults; the band shows it. */
    val activeCount: StateFlow<Int>

    /**
     * The band and the alarm screen's stripes are hidden for a short time, to see the screens as in
     * the app; they come back on their own.
     */
    val marksHidden: StateFlow<Boolean>

    /** Seconds every push counts as late, to test the delay handling. */
    val pushLateSeconds: Long

    /** Added first to the API client: they see each call as a whole, also one failing early. */
    val firstApiInterceptors: List<Interceptor>

    /** Added last to the API client: they see each attempt as sent. */
    val lastApiInterceptors: List<Interceptor>

    /** Added to the client without a token (login, refresh, connection test); never recording. */
    val plainInterceptors: List<Interceptor>

    /** A push as decrypted, null if it could not be; [receivedAt] is its elapsed realtime. */
    fun push(receivedAt: Long, decision: PushDecision, message: String?)

    /** What the device did with an alarm, e.g. that it rings. */
    fun alarmStep(alarmId: String, step: String)

    companion object {
        /** The development build's menu, which its band opens; not in the app. */
        const val MENU_ACTIVITY = "de.rimuru.avertly.devtools.DevMenuActivity"
    }
}

/** [DevTools] where nothing is injected, e.g. the theme. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DevToolsEntryPoint {
    fun devTools(): DevTools
}
