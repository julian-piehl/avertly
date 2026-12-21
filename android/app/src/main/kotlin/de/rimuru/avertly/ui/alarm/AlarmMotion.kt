package de.rimuru.avertly.ui.alarm

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.rimuru.avertly.ui.common.animationsOff
import kotlin.math.PI
import kotlin.math.cos

/**
 * The alarm screen's motion, all from one clock so every part keeps a fixed phase:
 * docs/technical/app/alarming.md#alarm-screen. Each function takes the milliseconds since the
 * motion started; nothing moves once the alarm is acknowledged or with animations turned off.
 */
object AlarmMotion {
    const val BREATH_MS = 4000L
    const val RING_MS = 3000L
    const val RING_DELAY_MS = 1500L
    const val NUDGE_MS = 6000L
    const val RING_GROWTH = 1.6f
    const val RING_ALPHA = 0.5f
    const val NUDGE_DP = 12f

    private val easeOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)
    private val nudgeEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** The glow's strength, 75 % to full and back over [BREATH_MS], starting low. */
    fun breath(ms: Long): Float {
        val t = (ms % BREATH_MS).toFloat() / BREATH_MS
        return 0.875f - 0.125f * cos(2 * PI.toFloat() * t)
    }

    /**
     * A ring sent from the icon's halo, the second [RING_DELAY_MS] after the first: its scale from
     * 1 to [RING_GROWTH] and its alpha, fading in quickly and out slowly. Null before it starts.
     */
    fun ring(ms: Long, index: Int): Pair<Float, Float>? {
        val since = ms - index * RING_DELAY_MS
        if (since < 0) return null
        val t = (since % RING_MS).toFloat() / RING_MS
        val scale = 1 + (RING_GROWTH - 1) * easeOut.transform(t)
        val alpha =
            if (t < 0.1f) RING_ALPHA * easeOut.transform(t / 0.1f)
            else RING_ALPHA * (1 - easeOut.transform((t - 0.1f) / 0.9f))
        return scale to alpha
    }

    /** The slider thumb's nudge in dp: out and back between 12 % and 24 % of every [NUDGE_MS]. */
    fun nudge(ms: Long): Float {
        val t = (ms % NUDGE_MS).toFloat() / NUDGE_MS
        fun part(from: Float, to: Float, easing: Easing) =
            easing.transform((t - from) / (to - from))
        return when {
            t < 0.12f || t >= 0.24f -> 0f
            t < 0.18f -> NUDGE_DP * part(0.12f, 0.18f, nudgeEasing)
            else -> NUDGE_DP * (1 - part(0.18f, 0.24f, nudgeEasing))
        }
    }

    /** Whether anything moves: only for an alarm still to acknowledge, and with animations on. */
    fun runs(acknowledged: Boolean, animationsOff: Boolean) = !acknowledged && !animationsOff
}

/**
 * Freezes the motion at this many milliseconds instead of running it, so screenshots show every
 * moving part at the same moment.
 */
val LocalFrozenMotion = compositionLocalOf<Long?> { null }

/**
 * The milliseconds since the motion started, or null while nothing moves. Infinite animations
 * follow Compose's policy, which pauses them in tests.
 */
@Composable
fun alarmMotionTime(acknowledged: Boolean): State<Long>? {
    val frozen = LocalFrozenMotion.current
    val off = animationsOff(LocalContext.current)
    val time = remember { mutableLongStateOf(frozen ?: 0L) }
    if (!AlarmMotion.runs(acknowledged, off && frozen == null)) return null
    if (frozen == null)
        LaunchedEffect(Unit) {
            val start = withInfiniteAnimationFrameMillis { it }
            while (true) withInfiniteAnimationFrameMillis { time.longValue = it - start }
        }
    return time
}
