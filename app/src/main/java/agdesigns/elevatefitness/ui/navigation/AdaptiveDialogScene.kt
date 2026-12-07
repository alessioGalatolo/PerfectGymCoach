package agdesigns.elevatefitness.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/**
 * Metadata key for entries that are full-screen dialogs on small windows (e.g. forms with a close
 * button), and that [AdaptiveDialogSceneStrategy] shows as floating dialogs on large ones.
 */
internal const val FULLSCREEN_DIALOG_METADATA_KEY = "fullscreen_dialog"

internal val FullscreenDialog: Map<String, Any> = mapOf(FULLSCREEN_DIALOG_METADATA_KEY to true)

/**
 * Shows the last entry as a floating dialog over the previous ones if it's marked with
 * [FULLSCREEN_DIALOG_METADATA_KEY] and [enabled] is true (large windows). Otherwise it doesn't
 * handle the entries, so the entry is shown full screen by the other strategies.
 */
class AdaptiveDialogSceneStrategy<T : Any>(private val enabled: Boolean) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        if (!enabled) return null
        val lastEntry = entries.lastOrNull() ?: return null
        if (lastEntry.metadata[FULLSCREEN_DIALOG_METADATA_KEY] != true) return null
        return AdaptiveDialogScene(
            key = lastEntry.contentKey,
            entry = lastEntry,
            previousEntries = entries.dropLast(1),
            overlaidEntries = entries.dropLast(1),
            onBack = onBack,
        )
    }
}

private class AdaptiveDialogScene<T : Any>(
    override val key: Any,
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {
    override val entries: List<NavEntry<T>> = listOf(entry)

    override val content: @Composable () -> Unit = {
        val lifecycleOwner = rememberLifecycleOwner()
        Dialog(
            onDismissRequest = onBack,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                // these are forms, don't lose the user's input on a stray tap
                dismissOnClickOutside = false,
            )
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(0.9f)
                        .fillMaxHeight(0.9f)
                ) {
                    Box(Modifier.clip(MaterialTheme.shapes.extraLarge)) {
                        entry.Content()
                    }
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || this::class != other::class) return false
        other as AdaptiveDialogScene<*>
        return key == other.key &&
                previousEntries == other.previousEntries &&
                overlaidEntries == other.overlaidEntries &&
                entry == other.entry
    }

    override fun hashCode(): Int =
        ((key.hashCode() * 31 + previousEntries.hashCode()) * 31 +
                overlaidEntries.hashCode()) * 31 + entry.hashCode()
}
