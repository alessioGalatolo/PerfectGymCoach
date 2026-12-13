package agdesigns.elevatefitness.presentation.screens.common

import androidx.compose.ui.res.painterResource
import androidx.annotation.DrawableRes
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ripple
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Screens taller than 224dp (e.g. 45mm watches) get bigger controls. */
val Configuration.isLargeScreen: Boolean get() = screenHeightDp > 224

/** Fills the biggest square that fits inside a round screen (the whole screen if not round). */
fun Modifier.fillMaxRectangle(): Modifier = composed {
    val configuration = LocalConfiguration.current
    var inset = 0.dp
    if (configuration.isScreenRound) {
        val screenHeightDp = configuration.screenHeightDp
        val screenWidthDp = configuration.smallestScreenWidthDp
        val maxSquareEdge = sqrt(((screenHeightDp * screenWidthDp) / 2).toDouble())
        inset = ((screenHeightDp - maxSquareEdge) / 2).toFloat().dp
    }
    fillMaxSize().padding(all = inset)
}

/**
 * Three-section screen layout: the [controlButtons] row is centered vertically, [mediaDisplay]
 * fills the space above it and [buttons] the space below it. Margins are proportional to the
 * screen size so the content stays inside a round screen.
 */
@Composable
fun PlayerLayout(
    mediaDisplay: @Composable BoxScope.() -> Unit,
    controlButtons: @Composable BoxScope.() -> Unit,
    buttons: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize()) {
        background()
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(contentAlignment = Alignment.Center, content = mediaDisplay)
                Box(contentAlignment = Alignment.Center, content = controlButtons)
                Box(contentAlignment = Alignment.Center, content = buttons)
            }
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val top = (height * 0.073f).roundToInt()
            val bottom = height - (height * 0.0416f).roundToInt()
            val topInset = (width * 0.0938f).roundToInt()
            val bottomInset = (width * 0.1248f).roundToInt()

            val middle = measurables[1].measure(
                Constraints(
                    minWidth = width,
                    maxWidth = width,
                    maxHeight = (bottom - top).coerceAtLeast(0)
                )
            )
            val middleY = top + (bottom - top - middle.height) / 2
            val upper = measurables[0].measure(
                Constraints.fixed(
                    (width - 2 * topInset).coerceAtLeast(0),
                    (middleY - top).coerceAtLeast(0)
                )
            )
            val lower = measurables[2].measure(
                Constraints.fixed(
                    (width - 2 * bottomInset).coerceAtLeast(0),
                    (bottom - middleY - middle.height).coerceAtLeast(0)
                )
            )
            layout(width, height) {
                upper.place(topInset, top)
                middle.place(0, middleY)
                lower.place(bottomInset, middleY + middle.height)
            }
        }
    }
}

/** Row of three controls, the middle one is a square of [middleSize]. */
@Composable
fun ControlButtonRow(
    leftButton: @Composable BoxScope.() -> Unit,
    middleButton: @Composable BoxScope.() -> Unit,
    rightButton: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    middleSize: Dp = if (LocalConfiguration.current.isLargeScreen) 72.dp else 60.dp,
) {
    Row(
        modifier = modifier.height(middleSize),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Absolute.Center,
    ) {
        Box(Modifier.fillMaxHeight().weight(1f), contentAlignment = Alignment.Center, content = leftButton)
        Box(Modifier.size(middleSize), contentAlignment = Alignment.Center, content = middleButton)
        Box(Modifier.fillMaxHeight().weight(1f), contentAlignment = Alignment.Center, content = rightButton)
    }
}

/**
 * Borderless icon button with an unbounded ripple, used for the side controls of a
 * [ControlButtonRow]. Looks the same in ambient mode (no background to dim).
 *
 * When [gestureAction] is given, the one-handed gesture triggers [onClick] too and its hint is
 * shown in place of the icon.
 */
@Composable
fun ControlIconButton(
    onClick: () -> Unit,
    @DrawableRes icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 32.dp,
    gestureAction: OneHandedAction? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = MaterialTheme.colorScheme.onSurface.let {
        if (enabled) it else it.copy(alpha = 0.38f)
    }
    Box(
        modifier = modifier
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 35.dp),
                onClick = onClick,
            )
            .then(
                if (gestureAction != null)
                    Modifier.oneHandedAction(
                        gestureAction,
                        label = contentDescription,
                        enabled = enabled,
                        interactionSource = interactionSource,
                        onGesture = onClick
                    )
                else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            val iconContent = @Composable {
                Icon(painterResource(icon), contentDescription, Modifier.size(iconSize), tint = contentColor)
            }
            if (gestureAction != null) {
                OneHandedActionIndicator(gestureAction, content = iconContent)
            } else {
                iconContent()
            }
        }
    }
}
