package agdesigns.elevatefitness.ui.common

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

/** Max width of a single column of text/cards, beyond this lines get too long to scan. */
val ReadableContentMaxWidth = 640.dp

/** Width of the container (screen or pane) from which content is laid out in two columns. */
val TwoColumnMinWidth = 720.dp

/** Max height of a full-width hero image, so it never takes the whole screen on wide windows. */
val HeroImageMaxHeight = 320.dp

/**
 * Centers the content and limits its width to [maxWidth]. Use for non-lazy containers;
 * for lazy lists prefer [readableContentPadding] so the whole width stays scrollable.
 */
fun Modifier.readableContentWidth(maxWidth: Dp = ReadableContentMaxWidth): Modifier =
    this
        .fillMaxWidth()
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = maxWidth)

/**
 * 3:2 full-width image whose height is capped at [maxHeight] (cropped by the image's
 * ContentScale) so it doesn't fill the screen on wide windows.
 */
fun Modifier.heroImage(
    aspectRatio: Float = 3f / 2f,
    maxHeight: Dp = HeroImageMaxHeight
): Modifier = this
    .fillMaxWidth()
    // heightIn + aspectRatio would draw over what is around it when the cap is reached
    .layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.constrainHeight(
            min((width / aspectRatio).roundToInt(), maxHeight.roundToPx())
        )
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(width, height) { placeable.place(0, 0) }
    }

/**
 * Returns [base] with extra horizontal padding so that the content of a lazy list placed in a
 * container of width [containerWidth] is centered and at most [maxWidth] wide.
 */
@Composable
fun readableContentPadding(
    containerWidth: Dp,
    base: PaddingValues = PaddingValues(),
    maxWidth: Dp = ReadableContentMaxWidth,
): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    val start = base.calculateStartPadding(layoutDirection)
    val end = base.calculateEndPadding(layoutDirection)
    val extra = ((containerWidth - start - end - maxWidth) / 2).coerceAtLeast(0.dp)
    return PaddingValues(
        start = start + extra,
        top = base.calculateTopPadding(),
        end = end + extra,
        bottom = base.calculateBottomPadding(),
    )
}

/** Whether this container is wide enough to lay its content out in two columns. */
val BoxWithConstraintsScope.isTwoColumn: Boolean
    get() = maxWidth >= TwoColumnMinWidth
