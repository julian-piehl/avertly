package de.rimuru.avertly.testing

import de.rimuru.avertly.domain.push.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Time that only moves when a test moves it; Unix seconds like [Clock]. */
@Singleton
class TestClock @Inject constructor() : Clock {
    var now = 1_800_000_000L

    override fun now() = now
}
