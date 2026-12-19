package app.tfdn.lirelle.ios

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SwipeEdgeWidth = 28.dp
private const val SwipePopFraction = 0.30f
private const val SwipePopVelocityPxPerSec = 600f

internal fun shouldPopOnSwipeEnd(offsetPx: Float, velocityPxPerSec: Float, widthPx: Int): Boolean {
    if (widthPx <= 0) return false
    return offsetPx >= widthPx * SwipePopFraction || velocityPxPerSec >= SwipePopVelocityPxPerSec
}

/**
 * Enables native-feeling iOS left-edge swipe-back navigation without interfering with inner horizontal scrolls.
 */
@Composable
internal fun SwipeBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val currentOnBack by rememberUpdatedState(onBack)
    val currentEnabled by rememberUpdatedState(enabled)
    val edgeWidthPx = with(LocalDensity.current) { SwipeEdgeWidth.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var containerWidthPx by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .onSizeChanged { containerWidthPx = it.width }
            .pointerInput(edgeWidthPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled || down.position.x > edgeWidthPx) return@awaitEachGesture
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                        if (overSlop > 0f) {
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch {
                                offsetX.snapTo((offsetX.value + overSlop).coerceAtLeast(0f))
                            }
                        }
                    } ?: return@awaitEachGesture

                    val completed = horizontalDrag(drag.id) { change ->
                        val delta = change.positionChange().x
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        scope.launch {
                            offsetX.snapTo((offsetX.value + delta).coerceAtLeast(0f))
                        }
                    }

                    val velocity = velocityTracker.calculateVelocity().x
                    val shouldPop = completed && shouldPopOnSwipeEnd(offsetX.value, velocity, containerWidthPx)
                    scope.launch {
                        if (shouldPop) {
                            currentOnBack()
                            offsetX.snapTo(0f)
                        } else {
                            offsetX.animateTo(0f)
                        }
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) },
        ) {
            content()
        }
    }
}
