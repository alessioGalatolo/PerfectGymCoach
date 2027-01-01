package agdesigns.elevatefitness.ui.screens.workout.components

import androidx.compose.material3.adaptive.Posture
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Where the screen is folded when the device stands on a surface like a laptop, null otherwise.
 * Something in the top half is easy to see from far, something in the bottom half is easy to tap.
 */
fun Posture.tabletopHinge(): Rect? =
    if (isTabletop) hingeList.firstOrNull { !it.isVertical }?.bounds else null

/** Shows [top] above the [hinge] and [bottom] below it. It has to fill the window. */
@Composable
fun TabletopPanes(
    hinge: Rect,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Layout(contents = listOf(top, bottom), modifier = modifier) { (tops, bottoms), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val topHeight = hinge.top.roundToInt().coerceIn(0, height)
        val bottomStart = hinge.bottom.roundToInt().coerceIn(topHeight, height)
        val topPlaceables = tops.map { it.measure(Constraints.fixed(width, topHeight)) }
        val bottomPlaceables =
            bottoms.map { it.measure(Constraints.fixed(width, height - bottomStart)) }
        layout(width, height) {
            topPlaceables.forEach { it.place(0, 0) }
            bottomPlaceables.forEach { it.place(0, bottomStart) }
        }
    }
}
