package agdesigns.elevatefitness.ui.common

import android.os.Bundle
import agdesigns.elevatefitness.MainActivity
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer

/** Opens another window of the app, next to this one if there is space. */
fun openNewWindow(activity: Activity) {
    val intent = Intent(activity, NewWindowActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
    if (activity.isInMultiWindowMode)
        // on a desktop (seen on Android 14), started from the activity it would open inside its window
        activity.applicationContext.startActivity(intent)
    else
        activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
}

/**
 * Opens [MainActivity] in the task it was started in. Android doesn't open a second window of a
 * singleTop activity that is already in front, even if asked for a new task: it only tells it.
 */
class NewWindowActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

/**
 * Whether the window can become full screen (true), go back to how it was (false) or neither (null).
 * Only for windows that share the screen, e.g. on a desktop or in split screen.
 */
@Composable
private fun canEnterFullscreen(entered: Boolean): Boolean? {
    val activity = LocalActivity.current
    LocalWindowInfo.current.containerSize // the mode only changes with the size
    return when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || activity == null -> null
        activity.isInMultiWindowMode -> true
        entered -> false
        else -> null
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun Activity.requestFullscreen(enter: Boolean) = requestFullscreenMode(
    if (enter) Activity.FULLSCREEN_MODE_REQUEST_ENTER else Activity.FULLSCREEN_MODE_REQUEST_EXIT,
    null // nothing to do if the system refuses
)

/** Whether this window became full screen from the app, with the menu or the shortcut. */
private val LocalEnteredFullscreen = staticCompositionLocalOf<MutableState<Boolean>> {
    error("The window needs a FullscreenState")
}

/** Holds what [fullscreenAction] needs to know about the window and enables [Shortcut.FULLSCREEN]. */
@Composable
fun FullscreenState(content: @Composable () -> Unit) {
    val entered = rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalEnteredFullscreen provides entered) {
        fullscreenAction()?.let { OnShortcut(Shortcut.FULLSCREEN, onPress = it.onClick) }
        content()
    }
}

/** Enters or exits full screen, null if the window doesn't share the screen. */
@Composable
fun fullscreenAction(): IconAndLabel? {
    val activity = LocalActivity.current ?: return null
    var entered by LocalEnteredFullscreen.current
    val enter = canEnterFullscreen(entered) ?: return null
    return IconAndLabel(
        icon = if (enter) sharedR.drawable.ic_fullscreen else sharedR.drawable.ic_fullscreen_exit,
        label = stringResource(if (enter) R.string.enter_fullscreen else R.string.exit_fullscreen)
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.requestFullscreen(enter)
            entered = enter
        }
    }
}

/**
 * Makes the icons of the status bar dark, for a light background, or light. The same goes for the
 * buttons of the title bar on desktops up to Android 14, which contrast with the color of the status
 * bar even if it is transparent. Newer versions choose the color of the title bar by themselves.
 */
fun Window.setDarkStatusBarIcons(view: View, dark: Boolean) {
    WindowCompat.getInsetsController(this, view).isAppearanceLightStatusBars = dark
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        @Suppress("DEPRECATION")
        statusBarColor = if (dark) TRANSPARENT_WHITE else Color.TRANSPARENT
    }
}

private const val TRANSPARENT_WHITE = 0x00FFFFFF

fun supportsPictureInPicture(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

@Composable
fun isInPictureInPicture(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    var inPictureInPicture by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> {
            inPictureInPicture = it.isInPictureInPictureMode
        }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPictureInPicture
}
