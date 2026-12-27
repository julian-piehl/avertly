package de.rimuru.avertly.testing

import de.rimuru.avertly.devtools.DevTools
import de.rimuru.avertly.domain.push.PushDecision
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Interceptor

/** No dev tools, for clients built outside Hilt as the app builds them. */
object NoTools : DevTools {
    override val activeCount = MutableStateFlow(0)
    override val marksHidden = MutableStateFlow(false)
    override val pushLateSeconds = 0L
    override val firstApiInterceptors = emptyList<Interceptor>()
    override val lastApiInterceptors = emptyList<Interceptor>()
    override val plainInterceptors = emptyList<Interceptor>()

    override fun push(receivedAt: Long, decision: PushDecision, message: String?) = Unit

    override fun alarmStep(alarmId: String, step: String) = Unit
}
