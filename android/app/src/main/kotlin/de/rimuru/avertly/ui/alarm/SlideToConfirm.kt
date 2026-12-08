package de.rimuru.avertly.ui.alarm

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * A pocket-safe button: the thumb must be dragged across almost the whole track, which stray
 * touches practically never do. Screen readers get it as a plain button.
 */
@Composable
fun SlideToConfirm(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    trackColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    thumbColor: Color = contentColor,
    arrowColor: Color = trackColor,
) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val thumb = height - 8.dp
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height).background(trackColor, CircleShape).semantics {
            role = Role.Button
            onClick(label) {
                onConfirm()
                true
            }
        }
    ) {
        val max = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }
        Text(
            label,
            color = contentColor,
            style = MaterialTheme.typography.titleMedium,
            modifier =
                // Centered on the track, kept clear of the thumb at both ends
                Modifier.align(Alignment.Center)
                    .padding(horizontal = thumb + 8.dp)
                    // Fades as the thumb covers it, a hint that it worked
                    .alpha(1f - (offset.value / max).coerceIn(0f, 1f)),
        )
        Box(
            Modifier.padding(4.dp)
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .size(thumb)
                .background(thumbColor, CircleShape)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state =
                        rememberDraggableState { delta ->
                            scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, max)) }
                        },
                    onDragStopped = {
                        if (offset.value >= max * CONFIRM_FRACTION) {
                            offset.snapTo(max)
                            onConfirm()
                        }
                        offset.animateTo(0f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_chevron_right), null, tint = arrowColor)
        }
    }
}

private const val CONFIRM_FRACTION = 0.9f
