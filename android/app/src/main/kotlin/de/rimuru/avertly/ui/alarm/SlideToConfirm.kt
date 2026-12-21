package de.rimuru.avertly.ui.alarm

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.rimuru.avertly.R
import kotlin.math.roundToInt

private enum class Slide {
    START,
    END,
}

/**
 * A pocket-safe button on Compose's anchoredDraggable: the thumb must be dragged across almost the
 * whole track; let go earlier, it springs back. Unlike the default, a quick flick does not count,
 * since stray touches can be fast but are rarely long. Screen readers get it as a plain button
 * named [actionLabel]. It grows with its [label] at large font sizes, and is excluded from the
 * system's back gesture, which would otherwise take a drag that starts at the screen's edge.
 */
@Composable
fun SlideToConfirm(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = label,
    height: Dp = 64.dp,
    trackColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    thumbColor: Color = contentColor,
    arrowColor: Color = trackColor,
    /** How far the resting thumb moves as a hint, read while placing it, so it may change often. */
    nudge: () -> Dp = { 0.dp },
) {
    val confirm by rememberUpdatedState(onConfirm)
    val state = remember { AnchoredDraggableState(Slide.START) }
    val fling = remember(state) { PositionalFling(state) }
    LaunchedEffect(state) {
        snapshotFlow { state.settledValue }
            .collect {
                if (it == Slide.END) {
                    confirm()
                    state.animateTo(Slide.START)
                }
            }
    }
    val thumb = height - 8.dp
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .systemGestureExclusion()
            .background(trackColor, CircleShape)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = actionLabel
                onClick(actionLabel) {
                    confirm()
                    true
                }
            }
    ) {
        val max = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }
        SideEffect {
            state.updateAnchors(
                DraggableAnchors {
                    Slide.START at 0f
                    Slide.END at max
                }
            )
        }
        // Read while drawing, not composing: it changes with every pixel of the drag
        fun offset() = state.offset.takeUnless { it.isNaN() } ?: 0f
        Text(
            label,
            color = contentColor,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            textAlign = TextAlign.Center,
            modifier =
                // Centered on the track, kept clear of the thumb at both ends
                Modifier.align(Alignment.Center)
                    .padding(horizontal = thumb + 8.dp, vertical = 8.dp)
                    // Fades as the thumb covers it, a hint that it worked
                    .graphicsLayer { alpha = 1f - (offset() / max).coerceIn(0f, 1f) },
        )
        Box(
            Modifier.align(Alignment.CenterStart)
                .padding(4.dp)
                .offset {
                    val rest = if (offset() == 0f) nudge().toPx() else 0f
                    IntOffset((offset() + rest).roundToInt(), 0)
                }
                .size(thumb)
                .background(thumbColor, CircleShape)
                .anchoredDraggable(state, Orientation.Horizontal, flingBehavior = fling),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = arrowColor)
        }
    }
}

/** On release: to the end only past [CONFIRM_FRACTION] of the way, else back; speed is ignored. */
private class PositionalFling(private val state: AnchoredDraggableState<Slide>) :
    TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        val start = state.requireOffset()
        val end = state.anchors.positionOf(Slide.END)
        val target =
            if (start >= end * CONFIRM_FRACTION) end else state.anchors.positionOf(Slide.START)
        var last = start
        animate(start, target) { value, _ ->
            scrollBy(value - last)
            last = value
            onRemainingDistanceUpdated(target - value)
        }
        return 0f
    }
}

private const val CONFIRM_FRACTION = 0.9f
