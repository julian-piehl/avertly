package de.rimuru.avertly.devtools

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.rimuru.avertly.domain.push.PushDecision
import javax.inject.Inject
import okhttp3.Interceptor

/** The app has no dev tools: nothing is recorded. */
class NoDevTools @Inject constructor() : DevTools {
    override fun push(receivedAt: Long, decision: PushDecision, message: String?) = Unit

    override fun alarmStep(alarmId: String, step: String) = Unit

    override val apiInterceptor: Interceptor? = null
}

@Module
@InstallIn(SingletonComponent::class)
interface DevToolsModule {
    @Binds fun devTools(tools: NoDevTools): DevTools
}
