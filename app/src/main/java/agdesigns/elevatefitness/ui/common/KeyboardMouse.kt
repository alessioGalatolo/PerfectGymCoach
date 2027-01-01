package agdesigns.elevatefitness.ui.common

import android.view.KeyEvent
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.round
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import androidx.core.view.ViewCompat

/**
 * Calls [onPress] when a key of the keyboard is pressed in this window and nothing else used it, so
 * typing in a text field or pressing a focused button still works as usual.
 *
 * @param onPress returns whether the key was used
 */
@Composable
private fun OnUnhandledKey(keyCode: Int, onPress: () -> Boolean) {
    val view = LocalView.current
    val currentOnPress by rememberUpdatedState(onPress)
    DisposableEffect(view, keyCode) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            event.keyCode == keyCode && event.hasNoModifiers() && when (event.action) {
                // keeping the key pressed repeats it
                KeyEvent.ACTION_DOWN -> event.repeatCount > 0 || currentOnPress()
                else -> true
            }
        }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}

/**
 * Esc does the same as going back, so it goes through the back handlers of the screen (e.g. the ones
 * that ask before discarding changes). It never closes the app. Menus and dialogs of Compose don't
 * need it: they have their own window and already close with Esc.
 */
@Composable
fun EscapeGoesBack() {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return
    OnUnhandledKey(KeyEvent.KEYCODE_ESCAPE) {
        dispatcher.hasEnabledCallbacks().also { if (it) dispatcher.onBackPressed() }
    }
}

/** Space plays or pauses, while this is in the composition and [enabled]. */
@Composable
fun SpaceTogglesPlayback(enabled: Boolean, togglePlayPause: () -> Unit) {
    OnUnhandledKey(KeyEvent.KEYCODE_SPACE) {
        if (enabled) togglePlayPause()
        enabled
    }
}

/**
 * Calls [onClick] with the position of a right click (or a tap with two fingers on a trackpad).
 * Without it a right click is the same as a left one. Compose only has this for text.
 */
fun Modifier.onSecondaryClick(onClick: (Offset) -> Unit): Modifier =
    pointerInput(onClick) {
        awaitEachGesture {
            // the initial pass comes before the clickables inside, which ignore consumed events
            var event: PointerEvent
            do {
                event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed)
            onClick(event.changes.first().position)
            event.changes.fastForEach { it.consume() }
            do {
                event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.fastForEach { it.consume() }
            } while (event.changes.fastAny { it.pressed })
        }
    }

/** State of the menu opened by a right click, see [contextMenu] and [ContextMenu]. */
@Stable
class ContextMenuState {
    var expanded by mutableStateOf(false)
    internal var position by mutableStateOf(Offset.Zero)
    internal val open: (Offset) -> Unit = {
        position = it
        expanded = true
    }
}

@Composable
fun rememberContextMenuState(): ContextMenuState = remember { ContextMenuState() }

/** A right click opens the [ContextMenu] with the same [state]. */
fun Modifier.contextMenu(state: ContextMenuState): Modifier = onSecondaryClick(state.open)

/** Menu with [items] next to the pointer. Place it at the top start of what has [contextMenu]. */
@Composable
fun ContextMenu(state: ContextMenuState, items: List<IconAndLabel>) {
    Box(Modifier.offset { state.position.round() }) {
        IconAndLabelMenu(
            expanded = state.expanded,
            onDismissRequest = { state.expanded = false },
            items = items
        )
    }
}
