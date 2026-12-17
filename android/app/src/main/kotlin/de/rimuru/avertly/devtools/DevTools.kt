package de.rimuru.avertly.devtools

import de.rimuru.avertly.domain.push.PushDecision
import okhttp3.Interceptor

/**
 * Where the development build's tools hook in. Its implementation lives in `src/dev`, compiled into
 * the development build alone; the app gets the one in `src/app`, which does nothing.
 */
interface DevTools {
    /** A push as decrypted, null if it could not be; [receivedAt] is its elapsed realtime. */
    fun push(receivedAt: Long, decision: PushDecision, message: String?)

    /** What the phone did with an alarm, e.g. that it rings. */
    fun alarmStep(alarmId: String, step: String)

    /** Added last to the API client, so it sees each attempt as sent. */
    val apiInterceptor: Interceptor?

    companion object {
        /** The development build's menu, which its band opens; not in the app. */
        const val MENU_ACTIVITY = "de.rimuru.avertly.devtools.DevMenuActivity"
    }
}
