package agdesigns.elevatefitness.utils

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.allVerticalHingeBounds
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.HingePolicy
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.occludingVerticalHingeBounds
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * Narrowest window that is split in two panes while in portrait (unfolded foldables, tablets).
 * Below this the detail pane would be too narrow to be useful next to the list.
 */
private val MIN_PORTRAIT_SPLIT_WIDTH = 720.dp

/**
 * Composable shorthand for [largeLandscapeDirective] that reads the current window info.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun largeLandscapeDirective(
    verticalHingePolicy: HingePolicy = HingePolicy.AvoidSeparating,
): PaneScaffoldDirective = largeLandscapeDirective(
    windowAdaptiveInfo = currentWindowAdaptiveInfoV2(),
    windowWidth = LocalWindowInfo.current.containerDpSize.width,
    verticalHingePolicy = verticalHingePolicy,
)

/** Whether list-detail flows currently show more than one pane side by side */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun isMultiPaneLayout(): Boolean = largeLandscapeDirective().maxHorizontalPartitions > 1

/**
 * Mimics Adaptive library PaneScaffoldDirective but also splits when in landscape, and in
 * portrait on medium-width windows that are at least [MIN_PORTRAIT_SPLIT_WIDTH] wide.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun largeLandscapeDirective(
    windowAdaptiveInfo: WindowAdaptiveInfo,
    windowWidth: Dp = Dp.Unspecified,
    verticalHingePolicy: HingePolicy = HingePolicy.AvoidSeparating,
): PaneScaffoldDirective {
    val windowSizeClass = windowAdaptiveInfo.windowSizeClass
    val isLandscape = windowSizeClass.minWidthDp > windowSizeClass.minHeightDp
    val isWideEnoughPortrait = windowWidth != Dp.Unspecified &&
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) &&
            windowWidth >= MIN_PORTRAIT_SPLIT_WIDTH

    val maxHorizontalPartitions: Int
    val horizontalPartitionSpacerSize: Dp
    val defaultPanePreferredWidth: Dp

    when {
        // Large/extra-large screens keep their original multi-pane behaviour
        windowSizeClass.minWidthDp == WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND -> {
            maxHorizontalPartitions = 2
            horizontalPartitionSpacerSize = 24.dp
            defaultPanePreferredWidth = PaneScaffoldDirective.Default.defaultPanePreferredWidth
        }
        windowSizeClass.minWidthDp > WindowSizeClass.WIDTH_DP_EXTRA_LARGE_LOWER_BOUND -> {
            maxHorizontalPartitions = 3
            horizontalPartitionSpacerSize = 24.dp
            defaultPanePreferredWidth = PaneScaffoldDirective.Default.defaultPanePreferredWidth
        }
        // Compact/Medium in landscape → two panes
        isLandscape -> {
            maxHorizontalPartitions = 2
            horizontalPartitionSpacerSize = 16.dp
            defaultPanePreferredWidth = PaneScaffoldDirective.Default.defaultPanePreferredWidth
        }
        // Medium in portrait (unfolded foldable, tablet) → two panes, with a narrower list pane
        // so the detail pane keeps a usable width
        isWideEnoughPortrait -> {
            maxHorizontalPartitions = 2
            horizontalPartitionSpacerSize = 16.dp
            defaultPanePreferredWidth = (windowWidth * 0.4f).coerceIn(280.dp, 360.dp)
        }
        // Compact/narrow Medium in portrait → single pane (original behaviour)
        else -> {
            maxHorizontalPartitions = 1
            horizontalPartitionSpacerSize = 0.dp
            defaultPanePreferredWidth = 412.dp
        }
    }

    val maxVerticalPartitions: Int
    val verticalPartitionSpacerSize: Dp

    if (
        windowAdaptiveInfo.windowPosture.isTabletop ||
        (maxHorizontalPartitions == 1 &&
                windowSizeClass.minHeightDp == WindowSizeClass.HEIGHT_DP_EXPANDED_LOWER_BOUND)
    ) {
        maxVerticalPartitions = 2
        verticalPartitionSpacerSize = 24.dp
    } else {
        maxVerticalPartitions = 1
        verticalPartitionSpacerSize = 0.dp
    }

    return PaneScaffoldDirective(
        maxHorizontalPartitions = maxHorizontalPartitions,
        horizontalPartitionSpacerSize = horizontalPartitionSpacerSize,
        maxVerticalPartitions = maxVerticalPartitions,
        verticalPartitionSpacerSize = verticalPartitionSpacerSize,
        defaultPanePreferredWidth = defaultPanePreferredWidth,
        defaultPanePreferredHeight = 420.dp,
        excludedBounds = getExcludedVerticalBounds(
            windowAdaptiveInfo.windowPosture,
            verticalHingePolicy,
        ),
        shouldAutoFocusCurrentDestination = false
    )
}

private fun getExcludedVerticalBounds(posture: Posture, hingePolicy: HingePolicy): List<Rect> {
    return when (hingePolicy) {
        HingePolicy.AvoidSeparating -> posture.separatingVerticalHingeBounds
        HingePolicy.AvoidOccluding -> posture.occludingVerticalHingeBounds
        HingePolicy.AlwaysAvoid -> posture.allVerticalHingeBounds
        else -> emptyList()
    }
}