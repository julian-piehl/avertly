package de.rimuru.avertly.devtools

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.domain.push.PushDecision
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor

/** The app has no dev tools: nothing is recorded or changed. */
class NoDevTools @Inject constructor() : DevTools {
    override val activeCount: StateFlow<Int> = MutableStateFlow(0)

    override val marksHidden: StateFlow<Boolean> = MutableStateFlow(false)

    override val pushLateSeconds = 0L

    override val firstApiInterceptors = emptyList<Interceptor>()

    override val lastApiInterceptors = emptyList<Interceptor>()

    override val plainInterceptors = emptyList<Interceptor>()

    override fun push(receivedAt: Long, decision: PushDecision, message: String?) = Unit

    override fun alarmStep(alarmId: String, step: String) = Unit
}

@Module
@InstallIn(SingletonComponent::class)
interface DevToolsModule {
    @Binds fun devTools(tools: NoDevTools): DevTools
}
