package agdesigns.elevatefitness.presentation.screens.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.ProgressIndicatorColors
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.drawCircularProgressIndicator

/**
 * A full screen ring that shows exactly the given progress, for values that are already animated.
 * CircularProgressIndicator animates every change of progress by itself, starting over each time:
 * it gets stuck when the progress changes at every frame.
 */
@Composable
fun ProgressRing(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    startAngle: Float = CircularProgressIndicatorDefaults.StartAngle,
    endAngle: Float = startAngle,
    strokeWidth: Dp = CircularProgressIndicatorDefaults.largeStrokeWidth,
    colors: ProgressIndicatorColors = ProgressIndicatorDefaults.colors(),
) {
    Spacer(
        modifier.fillMaxSize().drawBehind {
            drawCircularProgressIndicator(
                progress = progress(),
                colors = colors,
                strokeWidth = strokeWidth,
                startAngle = startAngle,
                endAngle = endAngle,
            )
        }
    )
}
