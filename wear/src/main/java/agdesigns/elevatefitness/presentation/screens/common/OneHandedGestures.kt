package agdesigns.elevatefitness.presentation.screens.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureClickIndicator
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureClickIndicatorState
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureConfiguration
import androidx.wear.compose.material3.onehandedgesture.OneHandedGesturePriority
import androidx.wear.compose.material3.onehandedgesture.oneHandedGesture
import androidx.wear.compose.material3.onehandedgesture.rememberOneHandedGestureConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One-handed gesture (Wear OS 7+, e.g. double pinch / wrist turn on Pixel Watch) bound to a control,
 * together with the state of its "gesture available" hint.
 * On devices without gesture support everything here is a no-op.
 *
 * Gestures are only active on the current pager page / top screen (LocalScreenIsActive), but
 * overlays drawn on top of a screen and dialogs must disable the gestures below them through
 * [androidx.wear.compose.material3.onehandedgesture.LocalOneHandedGestureEnabled].
 */
@Stable
class OneHandedAction internal constructor(
    val configuration: OneHandedGestureConfiguration,
    val indicatorState: OneHandedGestureClickIndicatorState,
    internal val scope: CoroutineScope,
) {
    // the indicator state only works once its OneHandedActionIndicator has been composed,
    // calling showIndicator() before that crashes (lateinit gestureManager)
    internal var indicatorsShown = 0
}

@Composable
fun rememberOneHandedAction(
    action: OneHandedGestureAction = OneHandedGestureAction.Primary,
    priority: OneHandedGesturePriority = OneHandedGesturePriority.Clickable,
): OneHandedAction {
    val configuration = rememberOneHandedGestureConfiguration(action = action, priority = priority)
    val scope = rememberCoroutineScope()
    return remember(configuration, scope) {
        OneHandedAction(configuration, OneHandedGestureClickIndicatorState(), scope)
    }
}

/**
 * Triggers [onGesture] when the gesture of [action] is performed.
 * Pass the control's [interactionSource] to get the same press feedback as a tap.
 * When [enabled] is false the gesture is unregistered.
 */
fun Modifier.oneHandedAction(
    action: OneHandedAction,
    label: String?,
    enabled: Boolean = true,
    enabledInAmbient: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    onGesture: () -> Unit,
): Modifier = if (!enabled) this else oneHandedGesture(
    gestureConfiguration = action.configuration,
    onGestureLabel = label,
    enabledInAmbient = enabledInAmbient,
    interactionSource = interactionSource,
    onGestureAvailable = {
        if (action.indicatorsShown > 0) {
            action.scope.launch { action.indicatorState.showIndicator() }
        }
    },
    onGesture = { onGesture() },
)

/**
 * Briefly replaces [content] with the gesture animation when the gesture becomes available.
 * [tint] should match the color of [content] (e.g. an icon's tint), defaults to [LocalContentColor].
 * Actions without an indicator still work, they just show no hint.
 */
@Composable
fun OneHandedActionIndicator(
    action: OneHandedAction,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    content: @Composable () -> Unit,
) {
    OneHandedGestureClickIndicator(
        gestureConfiguration = action.configuration,
        state = action.indicatorState,
        modifier = modifier,
        gestureIndicatorTint = tint,
        content = content,
    )
    DisposableEffect(action) {
        action.indicatorsShown++
        onDispose { action.indicatorsShown-- }
    }
}
