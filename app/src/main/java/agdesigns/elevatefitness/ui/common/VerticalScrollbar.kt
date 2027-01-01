package agdesigns.elevatefitness.ui.common

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.InteractiveScrollbarDefaults
import androidx.compose.material3.interactiveScrollbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.max

/**
 * Scrollbar of a vertical list, shown while it scrolls or when a mouse is over it. It can be dragged.
 *
 * @param contentPadding padding of the content that is below bars (e.g. the top app bar), so that
 * they don't cover the scrollbar. Place this before modifiers that change the size of the content.
 */
@Composable
fun Modifier.verticalScrollbar(
    state: ScrollableState,
    contentPadding: PaddingValues = PaddingValues()
): Modifier {
    val indicatorState = state.scrollIndicatorState ?: return this
    val scrollTo = { fraction: Float ->
        // the sizes of lazy lists are estimated and change while scrolling, so always start from
        // where the list is now
        val target = fraction * (indicatorState.contentSize - indicatorState.viewportSize)
        state.dispatchRawDelta(target - indicatorState.scrollOffset)
        Unit
    }
    return interactiveScrollbar(
        state = indicatorState,
        orientation = Orientation.Vertical,
        onThumbDrag = scrollTo,
        onTrackPress = scrollTo,
        // the inset is the same at both ends
        mainAxisTrackInset = max(
            contentPadding.calculateTopPadding(), contentPadding.calculateBottomPadding()
        ) + InteractiveScrollbarDefaults.MainAxisTrackInset
    )
}
