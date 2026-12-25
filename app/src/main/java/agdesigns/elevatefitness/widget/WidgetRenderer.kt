package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.BuildConfig
import agdesigns.elevatefitness.MainActivity
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.ui.theme.elevateFitnessColorScheme
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.ColorRes
import androidx.annotation.RequiresApi
import androidx.compose.material3.ColorScheme
import androidx.compose.remote.creation.compose.capture.RemoteCreationDisplayInfo
import androidx.compose.remote.creation.compose.capture.RemoteProfile
import androidx.compose.remote.creation.compose.capture.captureSingleRemoteDocument
import androidx.compose.remote.creation.compose.state.RemoteColor
import androidx.compose.remote.creation.compose.state.createThemedRemoteColor
import androidx.compose.remote.creation.compose.state.rc
import androidx.compose.remote.player.core.RemoteDocument
import androidx.compose.remote.player.view.RemoteComposePlayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.applyCanvas
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// what the player of Android 16, the first one with layouts, supports: newer ones are compatible
private const val BASELINE_DOCUMENT_API_LEVEL = 6
private const val BASELINE_PROFILE = 0
// themed colors need the profile for widgets, from Android 17
private const val WIDGETS_DOCUMENT_API_LEVEL = 7
private const val WIDGETS_PROFILE = 0x100

// ids of the actions inside of a document, matched to the pending intents of the RemoteViews
internal const val OPEN_ACTION_ID = 1
internal const val START_ACTION_ID = 2

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.BAKLAVA)
private val canPlayDocuments = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

class WidgetColors(
    val container: RemoteColor,
    val content: RemoteColor,
    val secondaryContent: RemoteColor,
    val track: RemoteColor,
    val accent: RemoteColor,
    val onAccent: RemoteColor
)

private enum class WidgetTheme { LIGHT, DARK, SYSTEM }

private fun widgetColors(context: Context, theme: WidgetTheme): WidgetColors {
    if (theme == WidgetTheme.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN)
        return systemWidgetColors(context)
    val scheme = elevateFitnessColorScheme(context, darkTheme = theme == WidgetTheme.DARK)
    return WidgetColors(
        container = scheme.surfaceContainer.rc,
        content = scheme.onSurface.rc,
        secondaryContent = scheme.onSurfaceVariant.rc,
        track = scheme.surfaceContainerHighest.rc,
        accent = scheme.primary.rc,
        onAccent = scheme.onPrimary.rc
    )
}

/**
 * Same colors as the app, read by the launcher when it draws. The variant of createThemedRemoteColor
 * that takes two colors must not be used: the player does not draw the text and is always light.
 */
@RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
private fun systemWidgetColors(context: Context): WidgetColors {
    val light = elevateFitnessColorScheme(context, darkTheme = false)
    val dark = elevateFitnessColorScheme(context, darkTheme = true)
    fun color(@ColorRes lightRes: Int, @ColorRes darkRes: Int, fallback: ColorScheme.() -> Color) =
        RemoteColor.createThemedRemoteColor(
            lightRes, darkRes, light.fallback().toArgb(), dark.fallback().toArgb()
        )
    return WidgetColors(
        container = color(
            android.R.color.system_surface_container_light,
            android.R.color.system_surface_container_dark
        ) { surfaceContainer },
        content = color(
            android.R.color.system_on_surface_light, android.R.color.system_on_surface_dark
        ) { onSurface },
        secondaryContent = color(
            android.R.color.system_on_surface_variant_light,
            android.R.color.system_on_surface_variant_dark
        ) { onSurfaceVariant },
        track = color(
            android.R.color.system_surface_container_highest_light,
            android.R.color.system_surface_container_highest_dark
        ) { surfaceContainerHighest },
        accent = color(
            android.R.color.system_primary_light, android.R.color.system_primary_dark
        ) { primary },
        onAccent = color(
            android.R.color.system_on_primary_light, android.R.color.system_on_primary_dark
        ) { onPrimary }
    )
}

/** Draws [widget] with Remote Compose for each of [sizes], the launcher picks the best one. */
suspend fun renderWidget(
    context: Context,
    sizes: List<WidgetSize>,
    widget: HomeWidget,
    state: WidgetState,
    // a parameter only for the tests
    asDocument: Boolean = canPlayDocuments
): RemoteViews {
    val views = (if (asDocument) sizes else sizes.limitBitmaps(context)).associateWith { size ->
        if (asDocument && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
            themedDocumentViews(context, size, widget, state)
        else
            bitmapViews(context, size, widget, state)
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && views.size > 1)
        RemoteViews(views.mapKeys { (size, _) -> SizeF(size.width, size.height) })
    else
        views.values.first()
}

data class WidgetSize(val width: Float, val height: Float) // dp

/** The sizes [id] has on the home screen (e.g., portrait and landscape). */
fun widgetSizes(context: Context, manager: AppWidgetManager, id: Int): List<WidgetSize> {
    val options = manager.getAppWidgetOptions(id)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        @Suppress("DEPRECATION") // the replacement is broken on some Android 13 builds
        val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            .orEmpty().filter { it.width > 0 && it.height > 0 }
        if (sizes.isNotEmpty())
            return sizes.map { WidgetSize(it.width, it.height) }.distinct()
    }
    val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val width = options.getInt(
        if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
    )
    val height = options.getInt(
        if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
    )
    // some launchers only give the size after the first update
    return listOf(
        if (width > 0 && height > 0) WidgetSize(width.toFloat(), height.toFloat())
        else WidgetSize(250f, 110f)
    )
}

private suspend fun captureWidget(
    context: Context,
    size: WidgetSize,
    widget: HomeWidget,
    state: WidgetState,
    theme: WidgetTheme,
    showStart: Boolean
): ByteArray {
    val colors = widgetColors(context, theme)
    return captureSingleRemoteDocument(
        context = context,
        creationDisplayInfo = RemoteCreationDisplayInfo(context, size.toPx(context)),
        profile = if (theme == WidgetTheme.SYSTEM)
            RemoteProfile(WIDGETS_DOCUMENT_API_LEVEL, WIDGETS_PROFILE)
        else
            RemoteProfile(BASELINE_DOCUMENT_API_LEVEL, BASELINE_PROFILE)
    ) {
        when (widget) {
            HomeWidget.NEXT_WORKOUT -> NextWorkoutWidget(state, size, colors, showStart)
            HomeWidget.WEEK -> WeekWidget(state.week, size, colors)
        }
    }.bytes
}

/** RemoteViews with bitmaps bigger than 1.5 times the screen are rejected by the system. */
private fun List<WidgetSize>.limitBitmaps(context: Context): List<WidgetSize> {
    val screen = context.resources.displayMetrics.run { widthPixels.toLong() * heightPixels }
    val total = sumOf { size -> size.toPx(context).let { it.width.toLong() * it.height } }
    return if (total <= screen) this else take(1)
}

private fun WidgetSize.toPx(context: Context): IntSize {
    val density = context.resources.displayMetrics.density
    return IntSize((width * density).roundToInt(), (height * density).roundToInt())
}

/** The launcher follows the theme of the system, also when the app is not running. */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
private suspend fun themedDocumentViews(
    context: Context,
    size: WidgetSize,
    widget: HomeWidget,
    state: WidgetState
): RemoteViews =
    // Android 17 throws if a document is nested in other views, the player of 16 does not draw
    // themed colors
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN)
        documentViews(context, size, widget, state, WidgetTheme.SYSTEM)
    else RemoteViews(context.packageName, R.layout.widget_themed).apply {
        addView(R.id.widget_light, documentViews(context, size, widget, state, WidgetTheme.LIGHT))
        addView(R.id.widget_dark, documentViews(context, size, widget, state, WidgetTheme.DARK))
    }

@RequiresApi(Build.VERSION_CODES.BAKLAVA)
private suspend fun documentViews(
    context: Context,
    size: WidgetSize,
    widget: HomeWidget,
    state: WidgetState,
    theme: WidgetTheme
): RemoteViews {
    val bytes = captureWidget(context, size, widget, state, theme, showStart = true)
    return RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(bytes)).build()).apply {
        setOnClickPendingIntent(OPEN_ACTION_ID, openIntent(context, widget, state))
        startIntent(context, state)?.let { setOnClickPendingIntent(START_ACTION_ID, it) }
    }
}

// the player has no public API yet, other than the one of the system from Android 16
@SuppressLint("RestrictedApi")
private suspend fun bitmapViews(
    context: Context,
    size: WidgetSize,
    widget: HomeWidget,
    state: WidgetState
): RemoteViews {
    val isNight = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
    val theme = if (isNight) WidgetTheme.DARK else WidgetTheme.LIGHT
    // a bitmap can only be tapped as a whole, so a start button would not work
    val bytes = captureWidget(context, size, widget, state, theme, showStart = false)
    val (width, height) = size.toPx(context)
    val bitmap = withContext(Dispatchers.Main) {
        val player = RemoteComposePlayer(context)
        player.setDocument(RemoteDocument(bytes))
        player.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        player.layout(0, 0, width, height)
        createBitmap(width, height).applyCanvas { player.draw(this) }
    }
    return RemoteViews(context.packageName, R.layout.widget_bitmap).apply {
        setImageViewBitmap(R.id.widget_image, bitmap)
        setContentDescription(R.id.widget_image, widgetDescription(context, widget, state))
        setOnClickPendingIntent(R.id.widget_image, openIntent(context, widget, state))
    }
}

private fun openIntent(context: Context, widget: HomeWidget, state: WidgetState): PendingIntent {
    val link = when {
        widget != HomeWidget.NEXT_WORKOUT -> null
        state.workoutInProgress -> "resumeworkout"
        // preview of the workout
        state.nextWorkout != null -> "workout/${state.nextWorkout.programId}"
        else -> null
    }
    return activityIntent(context, link)
}

private fun startIntent(context: Context, state: WidgetState): PendingIntent? = when {
    state.workoutInProgress -> activityIntent(context, "resumeworkout")
    state.nextWorkout != null ->
        activityIntent(context, "workout/${state.nextWorkout.programId}?start=true")
    else -> null
}

/** Opens a deep link of the app, or just the app if [link] is null. */
private fun activityIntent(context: Context, link: String?): PendingIntent {
    val intent = if (link == null)
        // same as from the launcher: brings back the app as it was left
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
    else
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData("${BuildConfig.PHONE_SCHEME}://$link".toUri())
    return PendingIntent.getActivity(
        context,
        0, // different links are different intents
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
