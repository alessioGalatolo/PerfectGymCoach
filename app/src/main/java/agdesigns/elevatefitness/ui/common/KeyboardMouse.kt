package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import android.content.Context
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.annotation.StringRes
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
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

/** Keyboard shortcuts of the app, listed by the system when Meta + / is pressed. */
enum class Shortcut(
    @StringRes val label: Int,
    val keyCode: Int,
    val modifiers: Int = 0,
    val isWorkout: Boolean = false,
) {
    GO_BACK(R.string.go_back_icon, KeyEvent.KEYCODE_ESCAPE),
    TAB_1(R.string.home, KeyEvent.KEYCODE_1, KeyEvent.META_CTRL_ON),
    TAB_2(R.string.history, KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON),
    TAB_3(R.string.statistics, KeyEvent.KEYCODE_3, KeyEvent.META_CTRL_ON),
    TAB_4(R.string.you, KeyEvent.KEYCODE_4, KeyEvent.META_CTRL_ON),
    PRIMARY_ACTION(R.string.shortcut_primary_action, KeyEvent.KEYCODE_N, KeyEvent.META_CTRL_ON),
    SEARCH(R.string.search_exercise, KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON),
    NEW_WINDOW(
        R.string.shortcut_new_window, KeyEvent.KEYCODE_N,
        KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
    ),
    FULLSCREEN(R.string.enter_fullscreen, KeyEvent.KEYCODE_F11),
    COMPLETE_SET(
        R.string.shortcut_complete_set, KeyEvent.KEYCODE_ENTER, KeyEvent.META_CTRL_ON, true
    ),
    PREVIOUS_EXERCISE(
        R.string.arrowback_icon_previous_ex, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.META_CTRL_ON, true
    ),
    NEXT_EXERCISE(
        R.string.arrowforward_icon_next_ex, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.META_CTRL_ON, true
    ),
    PLAY_PAUSE(R.string.shortcut_play_pause, KeyEvent.KEYCODE_SPACE, isWorkout = true);

    companion object {
        val TABS = listOf(TAB_1, TAB_2, TAB_3, TAB_4)
    }
}

/** What to return from `onProvideKeyboardShortcuts`. */
fun keyboardShortcutGroups(context: Context): List<KeyboardShortcutGroup> =
    Shortcut.entries.groupBy { it.isWorkout }.map { (isWorkout, shortcuts) ->
        KeyboardShortcutGroup(
            context.getString(if (isWorkout) R.string.shortcut_group_workout else R.string.app_name),
            shortcuts.map { KeyboardShortcutInfo(context.getString(it.label), it.keyCode, it.modifiers) }
        )
    }

/**
 * Calls [onPress] when [shortcut] is pressed in this window and nothing else used it, so typing in a
 * text field or pressing a focused button still works as usual.
 */
@Composable
fun OnShortcut(shortcut: Shortcut, enabled: Boolean = true, onPress: () -> Unit) {
    val view = LocalView.current
    val currentOnPress by rememberUpdatedState(onPress)
    if (!enabled) return
    DisposableEffect(view, shortcut) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
            val matches =
                event.keyCode == shortcut.keyCode && event.hasModifiers(shortcut.modifiers)
            // keeping the key pressed repeats it
            if (matches && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0)
                currentOnPress()
            matches
        }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}

/**
 * Like [OnShortcut] but it comes before what has the focus inside. Needed with Enter: Compose presses
 * the focused button with it, also together with Ctrl.
 */
fun Modifier.onShortcutPreview(shortcut: Shortcut, onPress: () -> Unit): Modifier =
    onPreviewKeyEvent {
        val event = it.nativeKeyEvent
        val matches = event.keyCode == shortcut.keyCode && event.hasModifiers(shortcut.modifiers)
        if (matches && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onPress()
        matches
    }

/**
 * Esc does the same as going back, so it goes through the back handlers of the screen (e.g. the ones
 * that ask before discarding changes). It never closes the app. Menus and dialogs of Compose don't
 * need it: they have their own window and already close with Esc.
 */
@Composable
fun EscapeGoesBack() {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher ?: return
    OnShortcut(Shortcut.GO_BACK) {
        if (dispatcher.hasEnabledCallbacks()) dispatcher.onBackPressed()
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
