package agdesigns.elevatefitness.ui.theme

import android.content.Context
import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

fun elevateFitnessColorScheme(
    context: Context,
    darkTheme: Boolean,
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true
): ColorScheme {
    val dynamicScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Some OEM ROMs report an SDK level whose system color resources they don't ship,
        // which makes the dynamic scheme throw: fall back to the static scheme instead
        try {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } catch (_: Resources.NotFoundException) {
            null
        }
    } else null
    return dynamicScheme ?: if (darkTheme) darkColorScheme() else lightColorScheme()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ElevateFitnessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = remember(context, darkTheme, dynamicColor) {
        elevateFitnessColorScheme(context, darkTheme, dynamicColor)
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = customTypography(),
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}

