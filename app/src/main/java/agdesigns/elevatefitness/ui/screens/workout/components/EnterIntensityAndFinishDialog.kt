package agdesigns.elevatefitness.ui.screens.workout.components

import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EnterIntensityAndFinishDialog(
    dialogIsOpen: Boolean,
    lastIntensity: Float?,
    dismissDialog: () -> Unit,
    completeWorkout: (Float) -> Unit
) {
    val sliderState = rememberSliderState(
        value = 50f,
        steps = 0,
        trackRange = 0f..100f,
    )
    var loadingRecap by rememberSaveable { mutableStateOf(false) }
    val finish = {
        // only once, e.g. the slider and the button could both fire
        if (!loadingRecap) {
            loadingRecap = true
            completeWorkout(sliderState.value)
        }
    }
    // With TalkBack every step of the slider counts as a finished drag: finishing on the first
    // one would not let the user choose a value, so they finish with the button instead
    val context = LocalContext.current
    val finishOnDrag = remember(context) {
        context.getSystemService(AccessibilityManager::class.java)
            ?.isTouchExplorationEnabled != true
    }

    if (dialogIsOpen) {
        AlertDialog(
            onDismissRequest = {
                dismissDialog()
            },
            title = {
                if (loadingRecap) {
                    Text(text = stringResource(R.string.loading_recap))
                } else {
                    Text(text = stringResource(R.string.how_intense_was_this_workout))
                }
            },
            text = {
                if (loadingRecap) {
                    Box (modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                } else {
                    Column {
                        var supportText = stringResource(R.string.workout_intensity_info)
                        if (lastIntensity != null) {
                            supportText += stringResource(R.string.workout_intensity_intensity_info)
                        }
                        Text(text = supportText)
                        SliderWithIndicator(
                            sliderState,
                            onValueChangeFinished = { if (finishOnDrag) finish() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            indicatorPosition = lastIntensity
                        )
                    }
                }
            },
            confirmButton = {
                // releasing the slider finishes the workout, the button is a fallback for when
                // that doesn't happen (or with TalkBack) and keeps the default value
                if (!loadingRecap) {
                    TextButton(onClick = finish) {
                        Text(stringResource(R.string.complete_workout))
                    }
                }
            },
            dismissButton = {
                // no dismiss button, use can go back by tapping outside the dialog
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SliderWithIndicator(
    sliderState: SliderState,
    indicatorPosition: Float?, // null or 0-100f
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val indicatorSize: Dp = 100.dp
    val thumbRadius: Dp = 2.dp
    val layoutDir = LocalLayoutDirection.current
    BoxWithConstraints(
        modifier = modifier
    ) {
        var xOffsetPx = 0
        if (indicatorPosition != null) {
            val maxW = this.maxWidth
            val density = LocalDensity.current

            // fraction of the track (0..1) for current value
            val start = sliderState.trackRange.start
            val end = sliderState.trackRange.endInclusive
            val rawFraction = ((indicatorPosition - start) / (end - start)).coerceIn(0f, 1f)
            val fraction = if (layoutDir == LayoutDirection.Rtl) 1f - rawFraction else rawFraction

            // Compute horizontal offset in px so the icon’s center matches the thumb center
            xOffsetPx = with(density) {
                val boxWidthPx = maxW.toPx()
                val thumbRPx = thumbRadius.toPx()
                val indicatorW = indicatorSize.toPx()
                val trackWidthPx = (boxWidthPx - 2f * thumbRPx).coerceAtLeast(0f)

                // thumb center moves from [thumbR, boxWidth - thumbR]
                val thumbCenterPx = thumbRPx + fraction * trackWidthPx
                (thumbCenterPx - indicatorW / 2f).roundToInt()
            }
        }
        // Stack: icon on top, slider at the bottom
        Box(Modifier.fillMaxWidth()) {
            if (indicatorPosition != null) {
                // The pointing icon (e.g., a downward arrow) sitting above the slider
                Icon(
                    painter = painterResource(sharedR.drawable.ic_expand_more), // points down at the slider
                    contentDescription = null,
                    modifier = Modifier
                        .size(indicatorSize)
                        .offset { IntOffset(x = xOffsetPx, y = 0) }
                        .align(Alignment.TopStart)
                )
            }

            // Give the icon a little breathing room above the slider
            Slider(
                state = sliderState,
                // since material3 1.5.0-alpha29 the callbacks live on the Slider, not on SliderState
                onValueChange = { sliderState.value = it },
                onValueChangeFinished = onValueChangeFinished,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(top = 70.dp) // space so the icon doesn't overlap thumb
            )
        }
    }
}
