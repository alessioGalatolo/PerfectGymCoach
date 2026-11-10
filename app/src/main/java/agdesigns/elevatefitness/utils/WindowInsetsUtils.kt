package agdesigns.elevatefitness.utils

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

/**
 * Like [androidx.compose.foundation.layout.recalculateWindowInsets], but measures where the layout
 * comes to rest instead of where it is drawn right now.
 *
 * The foundation modifier works from the current on-screen position, which includes the offsets
 * and transforms of running animations. While a screen slides out (e.g. on back), its far edge
 * goes past the window edge, the modifier reads that as extra inset to avoid, and the content
 * shrinks as it slides. Here the position comes from the lookahead pass of [lookaheadScope]
 * (a `SharedTransitionLayout`), where enter/exit slides and graphics layers do not apply, so the
 * insets stay the same for the whole transition.
 *
 * Insets that ancestors already consumed stay consumed. Outside the lookahead scope (e.g. a
 * dialog window) this falls back to the drawn position.
 */
@Composable
fun Modifier.recalculateWindowInsets(lookaheadScope: LookaheadScope): Modifier {
    val restingInsets = remember { RestingDistanceInsets() }
    return this
        .layout { measurable, constraints ->
            if (!constraints.hasFixedWidth || !constraints.hasFixedHeight) {
                // Same restriction as the foundation modifier: without a fixed size we cannot
                // place ourselves before measuring the content, so do not consume anything.
                restingInsets.update(0, 0, 0, 0)
                val placeable = measurable.measure(constraints)
                return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            val lookingAhead = isLookingAhead
            layout(constraints.maxWidth, constraints.maxHeight) {
                val coords = coordinates
                if (!lookingAhead && coords != null) {
                    updateRestingInsets(lookaheadScope, coords, restingInsets)
                }
                // Measure after updating so the content sees this frame's insets.
                measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight))
                    .place(0, 0)
            }
        }
        .consumeWindowInsets(restingInsets)
}

private fun Placeable.PlacementScope.updateRestingInsets(
    lookaheadScope: LookaheadScope,
    coords: LayoutCoordinates,
    restingInsets: RestingDistanceInsets,
) {
    val root = coords.findRootCoordinates()
    val scopeCoords = with(lookaheadScope) { lookaheadScopeCoordinates }
    val topLeft: Offset
    val size: IntSize
    if (scopeCoords.findRootCoordinates() === root) {
        with(lookaheadScope) {
            topLeft = scopeCoords.positionInRoot() + scopeCoords.localLookaheadPositionOf(coords)
            size = coords.toLookaheadCoordinates().size
        }
    } else {
        topLeft = coords.positionInRoot()
        size = coords.size
    }
    val left = topLeft.x.roundToInt()
    val top = topLeft.y.roundToInt()
    restingInsets.update(
        left = left.coerceAtLeast(0),
        top = top.coerceAtLeast(0),
        right = (root.size.width - left - size.width).coerceAtLeast(0),
        bottom = (root.size.height - top - size.height).coerceAtLeast(0),
    )
}

/** Distances from the window edges, in px, read lazily so changes only trigger a remeasure. */
private class RestingDistanceInsets : WindowInsets {
    private var left by mutableIntStateOf(0)
    private var top by mutableIntStateOf(0)
    private var right by mutableIntStateOf(0)
    private var bottom by mutableIntStateOf(0)

    // Writing an unchanged value does not invalidate readers
    fun update(left: Int, top: Int, right: Int, bottom: Int) {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = left
    override fun getTop(density: Density) = top
    override fun getRight(density: Density, layoutDirection: LayoutDirection) = right
    override fun getBottom(density: Density) = bottom
}
