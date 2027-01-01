package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import android.os.Build
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isCaptionBarVisible
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Whether the title bar of the window already has a back button, which apps can't remove: it is
 * there on desktops up to Android 14, newer versions have a title bar without it. A dialog covers
 * the title bar, so it always needs its own button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun titleBarHasBackButton(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM
            && WindowInsets.isCaptionBarVisible
            && LocalView.current.parent !is DialogWindowProvider

/**
 * Goes back from a screen, or closes it if [isClose]. It is not there when the title bar of the
 * window has the same button, so [onClick] must do what going back does.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NavigateUpButton(
    isClose: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    onClick: () -> Unit
) {
    if (titleBarHasBackButton()) return
    val label = stringResource(if (isClose) R.string.close_icon else R.string.go_back_icon)
    LabelTooltip(label) {
        IconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.iconButtonColors(containerColor = containerColor)
        ) {
            Icon(
                painterResource(if (isClose) sharedR.drawable.ic_close else sharedR.drawable.ic_arrow_back),
                label
            )
        }
    }
}
