package agdesigns.elevatefitness

import agdesigns.elevatefitness.ui.common.FullscreenState
import agdesigns.elevatefitness.ui.common.PlanDropTarget
import agdesigns.elevatefitness.ui.common.keyboardShortcutGroups
import agdesigns.elevatefitness.ui.common.setDarkStatusBarIcons
import android.view.KeyboardShortcutGroup
import android.view.Menu
import agdesigns.elevatefitness.data.ELEVATE_FITNESS_SHARE_EXTENSION
import agdesigns.elevatefitness.data.ELEVATE_FITNESS_SHARE_MIME_TYPE
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.SharableElement
import agdesigns.elevatefitness.ui.navigation.ReceivePlanDestination
import android.provider.OpenableColumns
import agdesigns.elevatefitness.ui.theme.ElevateFitnessTheme
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import androidx.compose.runtime.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import agdesigns.elevatefitness.data.db.entity.Theme
import agdesigns.elevatefitness.ui.common.OnDeviceAiLanguageCheck
import agdesigns.elevatefitness.ui.navigation.DeepLinkMatcher
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.HomeDestination
import agdesigns.elevatefitness.ui.navigation.NoDestination
import agdesigns.elevatefitness.ui.navigation.RootDestinationGraph
import agdesigns.elevatefitness.ui.navigation.Route
import agdesigns.elevatefitness.ui.navigation.WorkoutDestination
import android.net.Uri
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import kotlinx.serialization.json.Json
import agdesigns.elevatefitness.di.appGraph

private const val NAVIGATOR_STATE_KEY = "navigator"

/** Keeps the open screens when the activity is recreated, e.g., on rotation. */
class NavigatorHolder : ViewModel() {
    val navigator = DestinationsNavigator(HomeDestination)
}

class MainActivity : ComponentActivity() {

    private val preferences: PreferenceRepository by lazy { appGraph.preferences }
    private val navigatorHolder: NavigatorHolder by viewModels()
    private val navigator: DestinationsNavigator get() = navigatorHolder.navigator

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(NAVIGATOR_STATE_KEY, navigator.saveState())
    }

    /** A link or a file opened while the app is already open: it must not open a second time. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when (val destination = destinationOf(intent)) {
            null -> {} // e.g., from the launcher
            is WorkoutDestination -> navigator.navigateToWorkout(
                destination,
                openWorkoutStarted = appGraph.phoneWorkoutRepository.ongoingWorkoutStarted
            )
            else -> navigator.navigate(destination)
        }
    }

    /**
     * The screen for a link (shortcuts, widgets, watch) or a shared file. [NoDestination] if
     * nothing should be opened, null if the intent does not ask for a screen.
     */
    private fun destinationOf(intent: Intent): Route? {
        intent.data?.let { DeepLinkMatcher(it).match() }?.let { return it }

        // Handle incoming file imports
        val action = intent.action ?: return null
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return null

        val fileUri: Uri = (when (action) {
            Intent.ACTION_VIEW -> intent.data
            else -> @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }) ?: return null
        return destinationOfFile(fileUri, intent.type)
    }

    /** Same as [destinationOf], for a file that was opened, shared or dropped on the app. */
    private fun destinationOfFile(fileUri: Uri, mimeType: String?): Route? {
        // Accept if MIME type matches, or if the file's display name / URI path ends with .efplan
        val mimeTypeOk = mimeType == ELEVATE_FITNESS_SHARE_MIME_TYPE
        val displayName: String? = runCatching {
            contentResolver.query(
                fileUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        val nameOk = displayName?.endsWith(ELEVATE_FITNESS_SHARE_EXTENSION, ignoreCase = true) == true
            || fileUri.path?.endsWith(ELEVATE_FITNESS_SHARE_EXTENSION, ignoreCase = true) == true

        if (!mimeTypeOk && !nameOk) {
            Toast.makeText(this, getString(R.string.invalid_file_type), Toast.LENGTH_SHORT).show()
            return NoDestination
        }
        val sharedElement = runCatching {
            val json = contentResolver.openInputStream(fileUri)?.bufferedReader()?.readText()
                ?: return null
            Json.decodeFromString<SharableElement>(json)
        }.getOrNull() ?: return null
        return when (sharedElement.type) {
            SharableElement.Type.WORKOUT_PLAN -> ReceivePlanDestination(sharedElement.element)
            // other sharable types...
        }
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.addAll(keyboardShortcutGroups(this))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Only handle deeplinks/shared files and set the start destination on a genuine
        // cold start. On a config-change recreation (e.g. rotation) the same intent is
        // still attached to the activity, and the navigator's backstack is already
        // retained (NavigatorHolder), so re-running this would incorrectly
        // force navigation back to the start destination.
        if (savedInstanceState == null) {
            val destination = destinationOf(intent)
            if (destination is NoDestination) {
                finish() // nothing to open, just bring the app to the foreground
            }
            navigator.navigate(destination ?: HomeDestination)
        } else {
            // only if Android closed the app, otherwise the navigator is still there
            navigator.restoreState(savedInstanceState.getString(NAVIGATOR_STATE_KEY))
        }

        // Call enableEdgeToEdge() BEFORE setContent, with a default style.
        enableEdgeToEdge()

        setContent {
            val userPreference = preferences.getTheme().collectAsState(initial = Theme.SYSTEM)
            val systemTheme = isSystemInDarkTheme()
            val darkTheme by remember {
                derivedStateOf {
                    when (userPreference.value) {
                        Theme.SYSTEM -> systemTheme
                        Theme.LIGHT -> false
                        Theme.DARK -> true
                    }
                }
            }

            // Re-call enableEdgeToEdge() reactively when the theme changes,
            // but keep the initial call above to avoid flicker on first frame.
            val view = LocalView.current
            if (!view.isInEditMode) {
                // only when they change, or it would undo the colors set by the screens. The
                // configuration because enableEdgeToEdge sets its first style again when it changes
                DisposableEffect(darkTheme, LocalConfiguration.current) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        ) { darkTheme }
                    )
                    window.setDarkStatusBarIcons(view, dark = !darkTheme)
                    onDispose {}
                }
            }

            CompositionLocalProvider(LocalMetroViewModelFactory provides appGraph.metroViewModelFactory) {
                ElevateFitnessTheme (darkTheme = darkTheme) {
                    ProvideVicoTheme(rememberM3VicoTheme()) {
                        PlanDropTarget(onDrop = { uri ->
                            destinationOfFile(uri, contentResolver.getType(uri))
                                ?.takeIf { it !is NoDestination }
                                ?.let { navigator.navigate(it) }
                        }) {
                            FullscreenState { RootDestinationGraph(navigator = navigator) }
                        }
                        OnDeviceAiLanguageCheck()
                    }
                }
            }
        }
    }
}
