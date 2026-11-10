package agdesigns.elevatefitness.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState

class GroupedCardScope {
    internal val items = mutableListOf<Pair<@Composable () -> Unit, () -> Unit>>()

    fun subCard(
        onClick: () -> Unit = {},
        content: @Composable () -> Unit
    ) {
        items.add(content to onClick)
    }
}

/**
 * A single card split between items (similar to android's grouped notifications), built on the
 * material3 expressive [SegmentedListItem]: outer corners are large, inner ones small, and items
 * morph their shape when pressed.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(),
    content: GroupedCardScope.() -> Unit
) {
    // Not remembered: the builder may read state (e.g. via `by` delegates), and the lambda
    // instance is memoized by Compose, so remember(content) would keep stale items forever.
    val scope = GroupedCardScope().apply(content)
    val items = scope.items
    val listItemColors = colors.toSegmentedListItemColors()

    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        items.forEachIndexed { index, (item, onClick) ->
            SegmentedListItem(
                onClick = onClick,
                shapes = ListItemDefaults.segmentedShapes(index = index, count = items.size),
                colors = listItemColors,
                contentPadding = PaddingValues(GroupedCardPadding),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column { item() }
            }
        }
    }
}

private val GroupedCardPadding = 16.dp

/** Keeps the colors the call sites already pass for cards */
@Composable
private fun CardColors.toSegmentedListItemColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = containerColor,
        contentColor = contentColor,
        disabledContainerColor = disabledContainerColor,
        disabledContentColor = disabledContentColor,
    )

// ---- LazyList variant ----

class LazyGroupedCardScope {
    internal data class SubcardDetails(
        val content: @Composable () -> Unit,
        val onClick: (() -> Unit)? = null,
        val key: Any? = null,
        val reorderableLazyListState: ReorderableLazyListState? = null,
        val modifier: Modifier = Modifier
    )

    internal val subcards = mutableListOf<SubcardDetails>()

    fun subCard(
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) {
        subcards.add(
            SubcardDetails(
                content = content,
                onClick = onClick,
                modifier = modifier
            )
        )
    }

    fun reorderableSubCard(
        key: Any,
        reorderableLazyListState: ReorderableLazyListState,
        onClick: (() -> Unit),
        modifier: Modifier = Modifier,
        content: @Composable () -> Unit,
    ) {
        subcards.add(
            SubcardDetails(
                key = key,
                reorderableLazyListState = reorderableLazyListState,
                content = content,
                onClick = onClick,
                modifier = modifier
            )
        )
    }
}

fun LazyListScope.lazyGroupedCard(
    colors: CardColors? = null,
    innerCardPadding: Dp = GroupedCardPadding,
    content: LazyGroupedCardScope.() -> Unit
) {
    val scope = LazyGroupedCardScope().apply(content)
    val subcards = scope.subcards
    val lastIndex = subcards.lastIndex

    subcards.forEachIndexed { index, subcardDetails ->
        item(key = subcardDetails.key) {
            val haptics = LocalHapticFeedback.current
            val shapes = ListItemDefaults.segmentedShapes(index = index, count = subcards.size)
            if (subcardDetails.reorderableLazyListState != null && subcardDetails.key != null) {
                val interactionSource = remember { MutableInteractionSource() }
                ReorderableItem(
                    subcardDetails.reorderableLazyListState,
                    key = subcardDetails.key,
                ) {
                    InnerCard(
                        subcardDetails = subcardDetails,
                        shapes = shapes,
                        colors = colors,
                        innerCardPadding = innerCardPadding,
                        interactionSource = interactionSource,
                        modifier = Modifier.longPressDraggableHandle(
                            interactionSource = interactionSource,
                            onDragStarted = {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            },
                            onDragStopped = {
                                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            },
                        )
                    )
                }
            } else {
                InnerCard(
                    subcardDetails = subcardDetails,
                    shapes = shapes,
                    colors = colors,
                    innerCardPadding = innerCardPadding
                )
            }
            if (index != lastIndex) {
                Spacer(modifier = Modifier.height(ListItemDefaults.SegmentedGap))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LazyItemScope.InnerCard(
    subcardDetails: LazyGroupedCardScope.SubcardDetails,
    shapes: ListItemShapes,
    colors: CardColors?,
    innerCardPadding: Dp,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    modifier: Modifier = Modifier
) {
    val itemModifier = subcardDetails.modifier
        .then(modifier)
        .fillMaxWidth()
        .animateItem(
            fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
        )
    val listItemColors = (colors ?: CardDefaults.cardColors()).toSegmentedListItemColors()
    val padding = PaddingValues(innerCardPadding)
    if (subcardDetails.onClick != null) {
        SegmentedListItem(
            onClick = subcardDetails.onClick,
            shapes = shapes,
            colors = listItemColors,
            contentPadding = padding,
            interactionSource = interactionSource,
            modifier = itemModifier,
        ) {
            Column { subcardDetails.content() }
        }
    } else {
        // non-interactive variant, so the content can still use its own clickable modifiers
        SegmentedListItem(
            shapes = shapes,
            colors = listItemColors,
            contentPadding = padding,
            modifier = itemModifier,
        ) {
            Column { subcardDetails.content() }
        }
    }
}


// ---- Previews ----

@Preview
@Composable
fun GroupedCardPreview() {
    GroupedCard {
        subCard(onClick = { /* handle click */ }) { Text("Item 1") }
        subCard(onClick = { /* handle click */ }) { Text("Item 2") }
        subCard { Text("Item 3") }
    }
}

@Preview
@Composable
fun LazyGroupedCardPreview() {
    LazyColumn {
        lazyGroupedCard {
            subCard(onClick = { /* handle click */ }) { Text("Item 1") }
            subCard(onClick = { /* handle click */ }) { Text("Item 2") }
            subCard { Text("Item 3") }
        }
        // Other lazy items can be freely mixed in
        item { Spacer(Modifier.height(8.dp)) }
        lazyGroupedCard {
            subCard { Text("Standalone item") }
        }
    }
}