package de.rimuru.avertly.ui.home

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * [content] with a black cat behind the right edge: once the tap it is given comes [TAPS] times in
 * a row, each within [TAP_GAP_MS] of the last (like Android's build number), the cat peeks in, pats
 * the element that carries `target` twice, looks at you, knocks it off the screen, blinks slowly
 * and purrs; then it leaves and the element drops back.
 */
@Composable
internal fun CatPeek(content: @Composable (onTap: () -> Unit, target: Modifier) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val time = remember { Animatable(END) }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var row by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val layer = rememberGraphicsLayer()
    val running = time.value < END
    val onTap = {
        val now = SystemClock.uptimeMillis()
        taps = if (now - lastTap <= TAP_GAP_MS) taps + 1 else 1
        lastTap = now
        if (taps >= TAPS && !running) {
            taps = 0
            scope.launch {
                if (animationsOff(context)) {
                    purr(context)
                    return@launch
                }
                launch {
                    delay(PURR_AT)
                    purr(context)
                }
                time.snapTo(0f)
                time.animateTo(END, tween(END.toInt(), easing = LinearEasing))
            }
        }
    }
    val target =
        Modifier.onGloballyPositioned { row = it.boundsInRoot() }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                if (!Cat.lifted(time.value)) drawLayer(layer)
            }
    val ring = MaterialTheme.colorScheme.primary
    val card = MaterialTheme.colorScheme.surfaceContainer
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        content(onTap, target)
        if (running) {
            Canvas(Modifier.fillMaxSize().testTag(CAT_TAG)) {
                val t = time.value
                val dp = density
                val box = row.translate(-origin)
                // The element, drawn above everything while the cat has it, so its card can't clip
                // it
                if (Cat.lifted(t)) {
                    val move = Cat.row(t)
                    translate(box.left + move.x * dp, box.top + move.y * dp) {
                        rotate(move.rotation, Offset(box.width * 0.3f, box.height / 2)) {
                            drawRoundRect(card.copy(alpha = move.alpha), size = box.size)
                            layer.alpha = move.alpha
                            drawLayer(layer)
                            layer.alpha = 1f
                        }
                    }
                }
                translate(size.width - 140 * dp + Cat.pawX(t) * dp, box.center.y - 34 * dp) {
                    scale(dp, Offset.Zero) { paw() }
                }
                translate(size.width - 132 * dp + Cat.headX(t) * dp, box.bottom + 8 * dp) {
                    scale(dp, Offset.Zero) { head(t, ring) }
                }
            }
        }
    }
}

/** Where everything is at a time in ms, in dp and degrees. */
private object Cat {
    private val out = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)
    private val into = CubicBezierEasing(0.45f, 0f, 0.9f, 0.4f)
    private val bounce = CubicBezierEasing(0.3f, 1.4f, 0.6f, 1f)

    data class Move(val x: Float, val y: Float, val rotation: Float, val alpha: Float)

    /** While the cat's overlay, not the page, draws the element. */
    fun lifted(t: Float) = t in 1_400f..6_050f

    fun headX(t: Float) =
        if (t < 5_300f) 180f * (1 - at(t, 0f, 600f, out)) else 180f * at(t, 5_300f, 5_750f, into)

    fun pawX(t: Float) =
        when {
            t < 1_200f -> 150f * (1 - at(t, 700f, 1_200f, out))
            t in 1_250f..2_150f -> -16f * max(0f, sin(at(t, 1_250f, 2_150f) * 4 * PI.toFloat()))
            t < 2_900f -> 0f
            t < 3_110f -> -70f * at(t, 2_900f, 3_110f, out)
            else -> -70f + 220f * at(t, 3_110f, 3_600f, into)
        }

    fun row(t: Float): Move =
        when {
            t < 3_050f -> {
                val p = at(t, 1_400f, 2_300f)
                Move(0f, 0f, 2.5f * sin(p * 4 * PI.toFloat()) * (1 - p), 1f)
            }
            t < 5_500f -> {
                val p = at(t, 3_050f, 3_950f, into)
                Move(-480f * p, 560f * p, -75f * p, if (p < 1f) 1f else 0f)
            }
            else -> Move(0f, -90f * (1 - at(t, 5_500f, 6_050f, bounce)), 0f, at(t, 5_500f, 5_830f))
        }

    /** How far the eyes are open: a slow blink, which is cat for "I like you". */
    fun eyes(t: Float): Float {
        val p = at(t, 3_800f, 4_900f)
        val shut =
            when {
                p < 0.35f -> p / 0.35f
                p < 0.6f -> 1f
                else -> (1 - p) / 0.4f
            }
        return 1 - 0.9f * shut
    }

    /** 1 while the pupils look at the element, 0 once they look at you. */
    fun look(t: Float) = 1 - at(t, 2_200f, 2_550f)

    private fun at(t: Float, from: Float, to: Float, easing: Easing = LinearEasing) =
        easing.transform(((t - from) / (to - from)).coerceIn(0f, 1f))
}

private val FUR = Color(0xFF26252B)
private val CREASE = Color(0xFF55545C)
private val EAR = Color(0xFF6E4A57)
private val EYE = Color(0xFFF2C14E)
private val PUPIL = Color(0xFF0D0D10)
private val NOSE = Color(0xFFC98A95)
private val WHISKER = Color(0xFFCFCFD6)

/** The paw seen from above, toes to the left, its leg long enough to always leave the screen. */
private fun DrawScope.paw() {
    drawRoundRect(FUR, Offset(50f, 10f), Size(300f, 48f), CornerRadius(22f))
    drawOval(FUR, Offset(16f, 5f), Size(60f, 58f))
    for ((x, y) in listOf(19f to 13f, 12f to 28f, 12f to 42f, 19f to 56f)) {
        drawCircle(FUR, 11f, Offset(x, y))
    }
    for ((from, to) in
        listOf(
            Offset(17f, 21f) to Offset(26f, 23f),
            Offset(13f, 35f) to Offset(22f, 35f),
            Offset(17f, 49f) to Offset(26f, 47f),
        )) {
        drawLine(CREASE, from, to, 2.5f, StrokeCap.Round)
    }
}

/** The head peeking in, 170 by 150, with the purr's rings while it blinks. */
private fun DrawScope.head(t: Float, ring: Color) {
    for (start in listOf(3_900f, 4_400f)) {
        val p = ((t - start) / 1_100f).coerceIn(0f, 1f)
        if (p > 0f && p < 1f) {
            drawCircle(
                ring.copy(alpha = 0.5f * (1 - p)),
                110f * (0.6f + p),
                Offset(85f, 82f),
                style = Stroke(3f),
            )
        }
    }
    drawPath(triangle(18f, 66f, 30f, 4f, 76f, 40f), FUR)
    drawPath(triangle(152f, 66f, 140f, 4f, 94f, 40f), FUR)
    drawPath(triangle(31f, 48f, 37f, 20f, 56f, 37f), EAR)
    drawPath(triangle(139f, 48f, 133f, 20f, 114f, 37f), EAR)
    drawOval(FUR, Offset(7f, 32f), Size(156f, 116f))
    val look = Cat.look(t)
    for (x in listOf(57f, 113f)) {
        scale(1f, Cat.eyes(t), Offset(x, 84f)) {
            drawOval(EYE, Offset(x - 14f, 69f), Size(28f, 30f))
            drawOval(PUPIL, Offset(x - 4.5f - 5f * look, 74f - 2f * look), Size(9f, 22f))
        }
    }
    drawPath(triangle(79f, 106f, 91f, 106f, 85f, 113f), NOSE)
    val mouth =
        Path().apply {
            moveTo(85f, 113f)
            quadraticTo(80f, 122f, 70f, 117f)
            moveTo(85f, 113f)
            quadraticTo(90f, 122f, 100f, 117f)
        }
    drawPath(mouth, CREASE, style = Stroke(2.5f, cap = StrokeCap.Round))
    for ((from, to) in
        listOf(
            Offset(50f, 112f) to Offset(14f, 106f),
            Offset(50f, 120f) to Offset(16f, 126f),
            Offset(120f, 112f) to Offset(156f, 106f),
            Offset(120f, 120f) to Offset(154f, 126f),
        )) {
        drawLine(WHISKER, from, to, 2f, StrokeCap.Round)
    }
}

private fun triangle(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
    Path().apply {
        moveTo(x1, y1)
        lineTo(x2, y2)
        lineTo(x3, y3)
        close()
    }

/**
 * Whether the system turned animations off, e.g. Remove animations in the accessibility settings.
 */
private fun animationsOff(context: Context) =
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f

/** A soft, quick buzz for about a second. */
private fun purr(context: Context) {
    val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
        }
    val timings = LongArray(PURR_PULSES * 2) { 20L }
    val amplitudes = IntArray(PURR_PULSES * 2) { if (it % 2 == 0) PURR_AMPLITUDE else 0 }
    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
}

internal const val CAT_TAG = "cat"
private const val TAPS = 7
private const val TAP_GAP_MS = 1_000L
private const val END = 6_100f
private const val PURR_AT = 3_900L
private const val PURR_PULSES = 25
private const val PURR_AMPLITUDE = 60
