@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package agdesigns.elevatefitness.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent

private typealias SceneTransitionScope = AnimatedContentTransitionScope<Scene<*>>

// Whole screens move with the standard scheme: the expressive spatial springs overshoot, which
// briefly uncovers the screen underneath at the edge. Shared elements keep the expressive ones.
private val ScreenMotion = MotionScheme.standard()

// ---------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------

/** Material shared axis (X): both screens move, the outgoing one less, for a sense of depth. */
private fun SceneTransitionScope.sharedAxisForward(): ContentTransform =
    slideIntoContainer(SlideDirection.Start, ScreenMotion.slowSpatialSpec()) { it / 4 } +
            fadeIn(ScreenMotion.slowEffectsSpec()) togetherWith
            slideOutOfContainer(SlideDirection.Start, ScreenMotion.slowSpatialSpec()) { it / 8 } +
            fadeOut(ScreenMotion.fastEffectsSpec())

private fun SceneTransitionScope.sharedAxisBackward(): ContentTransform =
    slideIntoContainer(SlideDirection.End, ScreenMotion.slowSpatialSpec()) { it / 8 } +
            fadeIn(ScreenMotion.slowEffectsSpec()) togetherWith
            slideOutOfContainer(SlideDirection.End, ScreenMotion.slowSpatialSpec()) { it / 4 } +
            fadeOut(ScreenMotion.fastEffectsSpec())

// IMPORTANT: don't scale whole screens in these transitions. Every
// entry is wrapped in recalculateWindowInsets() (see RootGraph), which measures the entry's
// distance from the window edges *including graphics layer transforms*. A scaled screen looks
// inset from the top/bottom, so its status/navigation bar padding collapses mid-animation, and
// every frame forces a remeasure of the whole entry subtree during placement, which together
// with shared elements can loop forever (ANR during predictive back). Vertical slides have the
// same issue to a lesser extent (FullscreenDialogTransition): keep them to short, one-off moves.

/**
 * Material fade through, for destinations that are not spatially related (bottom bar tabs): the
 * outgoing screen fades out quickly before the incoming one fades in, so the two layouts are
 * never visible on top of each other. (The spec also scales the incoming screen from 92%; see
 * the note above for why it doesn't here.)
 */
private fun fadeThrough(): ContentTransform =
    fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) togetherWith
            fadeOut(tween(90, easing = FastOutLinearInEasing))

/** The incoming screen fades in over the outgoing one, used for container transforms. */
internal fun fadeOverForward(): ContentTransform =
    fadeIn(ScreenMotion.slowEffectsSpec()) togetherWith ExitTransition.None

internal fun fadeOverBackward(): ContentTransform =
    EnterTransition.None togetherWith fadeOut(ScreenMotion.slowEffectsSpec())

// Quick fades used when a push/pop only changes the layout of panes that stay on screen
private fun paneExpansion(): ContentTransform =
    fadeIn(ScreenMotion.defaultEffectsSpec()) togetherWith ExitTransition.None

private fun paneCollapse(): ContentTransform =
    EnterTransition.None togetherWith fadeOut(ScreenMotion.defaultEffectsSpec())

private const val PREDICTIVE_BACK_MILLIS = 400

/**
 * Predictive back: the outgoing screen follows the finger while staying opaque, and only fades
 * out at the end. The gesture seeks the transition linearly, so linear tweens make the screen
 * track the finger; after the gesture commits, the rest of the transition (including the fade)
 * plays out. The Android guidance also shrinks the screen, which we can't do (see note above).
 */
internal fun SceneTransitionScope.predictiveBack(swipeEdge: Int): ContentTransform {
    // Swiping from the left edge moves the screen right, and vice versa
    val direction = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1 else 1
    return EnterTransition.None togetherWith
            slideOutHorizontally(tween(PREDICTIVE_BACK_MILLIS, easing = LinearEasing)) {
                direction * it
            } +
            fadeOut(tween(PREDICTIVE_BACK_MILLIS / 4))//, delayMillis = PREDICTIVE_BACK_MILLIS * 1 / 4))
}

// ---------------------------------------------------------------------------------------------
// Navigation type detection
// ---------------------------------------------------------------------------------------------

/**
 * On wide windows a push can turn the current single pane into a multi-pane scene that still
 * shows it (e.g. Statistics -> Statistics + ExerciseStats), and a pop can do the opposite.
 * Moving the whole scene would also move the pane that was already on screen.
 */
private fun SceneTransitionScope.onlyPanesChange(): Boolean {
    val initial = initialState.entries.map { it.contentKey }
    val target = targetState.entries.map { it.contentKey }
    return target.containsAll(initial) || initial.containsAll(target)
}

/**
 * Whether [to] sits on top of [from] in the back stack. This is false when switching to a bottom
 * bar tab whose stack is deeper than its root: the navigator sees a new entry, but it is not
 * "forward" from what was on screen, so it should not slide.
 */
private fun isStackedOn(to: Scene<*>, from: Scene<*>): Boolean {
    val fromTop = from.entries.lastOrNull()?.contentKey ?: return false
    return (to.previousEntries + to.entries).any { it.contentKey == fromTop }
}

// ---------------------------------------------------------------------------------------------
// Entry metadata
// ---------------------------------------------------------------------------------------------

/** Default for screens pushed on top of another one. */
val SlideTransition = NavDisplay.transitionSpec {
    when {
        onlyPanesChange() -> paneExpansion()
        isStackedOn(targetState, initialState) -> sharedAxisForward()
        else -> fadeThrough()
    }
} + NavDisplay.popTransitionSpec {
    when {
        onlyPanesChange() -> paneCollapse()
        isStackedOn(initialState, targetState) -> sharedAxisBackward()
        else -> fadeThrough()
    }
} + NavDisplay.predictivePopTransitionSpec { swipeEdge ->
    predictiveBack(swipeEdge)
}

/**
 * Bottom bar destinations. Going back from a tab lands on another tab, which is not spatially
 * related either, so predictive back fades through too instead of sliding the screen away.
 */
val FadeThroughTransition = NavDisplay.transitionSpec {
    fadeThrough()
} + NavDisplay.popTransitionSpec {
    fadeThrough()
} + NavDisplay.predictivePopTransitionSpec {
    fadeThrough()
}

/**
 * Screens reached through a shared element container transform: the shared bounds do the
 * spatial movement, so the screen itself only fades (a slide would fight the transform).
 */
val ContainerTransformTransition = NavDisplay.transitionSpec {
    fadeOverForward()
} + NavDisplay.popTransitionSpec {
    fadeOverBackward()
} + NavDisplay.predictivePopTransitionSpec {
    fadeOverBackward()
}

val FullscreenDialogTransition = NavDisplay.transitionSpec {
    slideIntoContainer(SlideDirection.Up, ScreenMotion.slowSpatialSpec()) +
            fadeIn(ScreenMotion.slowEffectsSpec()) togetherWith
            ExitTransition.None
} + NavDisplay.popTransitionSpec {
    EnterTransition.None togetherWith
            slideOutOfContainer(SlideDirection.Down, ScreenMotion.slowSpatialSpec()) +
            fadeOut(ScreenMotion.slowEffectsSpec())
} + NavDisplay.predictivePopTransitionSpec { swipeEdge ->
    predictiveBack(swipeEdge)
}
