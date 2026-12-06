package agdesigns.elevatefitness.presentation.screens.common

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs

/**
 * Rotary behavior for changing a value (not scrolling): crown/bezel events are accumulated and
 * [onValueChange] is called with the accumulated delta once it is big enough. On low resolution
 * devices (rotating bezel) every tick is reported as ±1.
 */
@Composable
fun rememberAccumulatedRotaryBehavior(onValueChange: (change: Float) -> Unit): RotaryScrollableBehavior {
    val isLowRes = LocalContext.current.packageManager
        .hasSystemFeature("android.hardware.rotaryencoder.lowres")
    val onValueChangeState = rememberUpdatedState(onValueChange)
    return remember(isLowRes) { AccumulatedRotaryBehavior(isLowRes, onValueChangeState) }
}

private class AccumulatedRotaryBehavior(
    private val isLowRes: Boolean,
    private val onValueChange: State<(change: Float) -> Unit>,
) : RotaryScrollableBehavior {
    private var accumulatedDistance = 0f
    private var lastAccumulatedEventTimeMs = 0L
    private var lastUpdateTimeMs = 0L

    override suspend fun CoroutineScope.performScroll(
        timestampMillis: Long,
        delta: Float,
        inputDeviceId: Int,
        orientation: Orientation,
    ) {
        val change = if (isLowRes) Math.signum(delta) else delta
        // keep accumulating events that arrive close together, otherwise start over
        accumulatedDistance = if (timestampMillis - lastAccumulatedEventTimeMs <= ACCUMULATION_THRESHOLD_MS) {
            accumulatedDistance + change
        } else {
            change
        }
        lastAccumulatedEventTimeMs = timestampMillis

        val tooSmall = !isLowRes && abs(accumulatedDistance) < MIN_VALUE_CHANGE_DISTANCE_PX
        val rateLimited = timestampMillis - lastUpdateTimeMs < RATE_LIMIT_COOL_DOWN_MS
        if (tooSmall || rateLimited) return

        onValueChange.value(accumulatedDistance)
        lastUpdateTimeMs = timestampMillis
        accumulatedDistance = 0f
    }

    private companion object {
        const val ACCUMULATION_THRESHOLD_MS = 200L
        const val MIN_VALUE_CHANGE_DISTANCE_PX = 48f
        const val RATE_LIMIT_COOL_DOWN_MS = 30L
    }
}
