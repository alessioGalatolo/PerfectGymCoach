package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.utils.initial
import agdesigns.elevatefitness.R
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.remote.creation.compose.action.hostAction
import androidx.compose.remote.creation.compose.capture.RemoteImageVector
import androidx.compose.remote.creation.compose.capture.vectorResource
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteCanvas
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.layout.RemoteText
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.RemoteRole
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.clip
import androidx.compose.remote.creation.compose.modifier.contentDescription
import androidx.compose.remote.creation.compose.modifier.fillMaxHeight
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.height
import androidx.compose.remote.creation.compose.modifier.padding
import androidx.compose.remote.creation.compose.modifier.role
import androidx.compose.remote.creation.compose.modifier.semantics
import androidx.compose.remote.creation.compose.modifier.size
import androidx.compose.remote.creation.compose.modifier.width
import androidx.compose.remote.creation.compose.shapes.RemoteRoundedCornerShape
import androidx.compose.remote.creation.compose.state.RemoteColor
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.remote.creation.compose.state.rsp
import androidx.compose.remote.creation.compose.text.RemoteFontWeight
import androidx.compose.remote.creation.compose.text.RemoteTextAlign
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.compose.remote.creation.compose.vector.RemoteVectorPainter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.plusDays

private const val PADDING_DP = 16
private const val COMPACT_PADDING_DP = 12
// below this height there is only space for two lines of text
private const val COMPACT_HEIGHT_DP = 100f
// narrower than this the button would leave no space for the name
private const val MIN_WIDTH_FOR_START_DP = 180f
private const val BUTTON_HEIGHT_DP = 48
private const val TITLE_SP = 20
private const val TITLE_LINE_SP = 26
private const val LABEL_LINE_SP = 18
private const val EXERCISE_LINE_SP = 20
private const val DAY_SIZE_DP = 28
private const val DAYS_IN_WEEK = 7

@RemoteComposable
@Composable
fun NextWorkoutWidget(
    state: WidgetState,
    size: WidgetSize,
    colors: WidgetColors,
    showStart: Boolean
) {
    val next = state.nextWorkout
    val label = stringResource(
        if (state.workoutInProgress) R.string.widget_workout_in_progress
        else R.string.widget_next_workout_label
    )
    val compact = size.height < COMPACT_HEIGHT_DP
    // the workout in progress may not be the next one of the plan: its name is not shown
    val title = when {
        // the button of the bigger layout already says resume
        state.workoutInProgress -> if (compact) stringResource(R.string.resume) else label
        next != null -> next.name
        else -> stringResource(R.string.widget_no_plan)
    }
    val exercises = if (state.workoutInProgress) emptyList() else next?.exerciseNames.orEmpty()
    val detail = when {
        state.workoutInProgress -> null
        next == null -> stringResource(R.string.widget_no_plan_info)
        else -> pluralStringResource(R.plurals.widget_exercises, exercises.size, exercises.size)
    }
    val canStart = showStart && size.width >= MIN_WIDTH_FOR_START_DP &&
            (next != null || state.workoutInProgress)

    if (compact) {
        val textWidth = size.width - 2 * COMPACT_PADDING_DP - if (canStart) 56 else 0
        WidgetContainer(colors) {
            RemoteRow(
                modifier = RemoteModifier.fillMaxSize(),
                verticalAlignment = RemoteAlignment.CenterVertically
            ) {
                RemoteBox(
                    modifier = RemoteModifier
                        .weight(1f.rf)
                        .fillMaxHeight()
                        .clickable(hostAction(OPEN_ACTION_ID))
                        .padding(horizontal = COMPACT_PADDING_DP.rdp),
                    contentAlignment = RemoteAlignment.CenterStart
                ) {
                    RemoteColumn {
                        BodyText(label, colors.secondaryContent, sizeSp = 12, textWidth)
                        TitleText(title, colors, sizeSp = 16, textWidth)
                    }
                }
                if (canStart) {
                    StartButton(colors, label = null)
                    RemoteBox(RemoteModifier.width(COMPACT_PADDING_DP.rdp))
                }
            }
        }
        return
    }

    val textWidth = size.width - 2 * PADDING_DP
    val titleLines = if (fits(title, TITLE_SP, textWidth, LocalContext.current)) 1 else 2
    WidgetContainer(colors) {
        RemoteColumn(modifier = RemoteModifier.fillMaxSize()) {
            RemoteColumn(
                modifier = RemoteModifier
                    .weight(1f.rf)
                    .fillMaxWidth()
                    .clickable(hostAction(OPEN_ACTION_ID))
                    .padding(start = PADDING_DP.rdp, top = PADDING_DP.rdp, end = PADDING_DP.rdp)
            ) {
                if (!state.workoutInProgress)
                    BodyText(label, colors.secondaryContent, sizeSp = 12, textWidth)
                TitleText(title, colors, TITLE_SP, textWidth, titleLines)
                // as many exercises as there is space for
                val fontScale = LocalConfiguration.current.fontScale
                val freeHeight = size.height - 2 * PADDING_DP - BUTTON_HEIGHT_DP -
                        (LABEL_LINE_SP + titleLines * TITLE_LINE_SP) * fontScale
                val lines = (freeHeight / (EXERCISE_LINE_SP * fontScale)).toInt().coerceAtLeast(0)
                exercises.take(lines).forEach {
                    BodyText(it, colors.content, sizeSp = 14, textWidth)
                }
            }
            RemoteRow(modifier = RemoteModifier.fillMaxWidth()) {
                RemoteBox(
                    modifier = RemoteModifier
                        .weight(1f.rf)
                        .height((BUTTON_HEIGHT_DP + PADDING_DP).rdp)
                        .clickable(hostAction(OPEN_ACTION_ID))
                        .padding(start = PADDING_DP.rdp, bottom = PADDING_DP.rdp),
                    contentAlignment = RemoteAlignment.CenterStart
                ) {
                    if (detail != null) BodyText(
                        detail, colors.secondaryContent, sizeSp = 14,
                        // the label of the button is short
                        if (canStart) textWidth - 88 else textWidth
                    )
                }
                if (canStart) {
                    StartButton(
                        colors,
                        label = stringResource(
                            if (state.workoutInProgress) R.string.resume else R.string.widget_start
                        ).takeIf { size.width >= 200 }
                    )
                    RemoteBox(RemoteModifier.width(PADDING_DP.rdp))
                }
            }
        }
    }
}

@RemoteComposable
@Composable
fun WeekWidget(week: WeekProgress, size: WidgetSize, colors: WidgetColors) {
    val progress = weekProgressText(LocalContext.current, week)
    val streak = streakText(LocalContext.current, week)
    val compact = size.height < COMPACT_HEIGHT_DP
    val padding = if (compact) COMPACT_PADDING_DP else PADDING_DP
    // the content is centered, and in landscape a row of the launcher has no space to spare
    val verticalPadding = if (compact) 0 else PADDING_DP
    val textWidth = size.width - 2 * padding
    val showDays = !compact && size.width >= DAYS_IN_WEEK * DAY_SIZE_DP + 2 * PADDING_DP

    WidgetContainer(colors) {
        RemoteColumn(
            modifier = RemoteModifier
                .fillMaxSize()
                .clickable(hostAction(OPEN_ACTION_ID))
                .padding(horizontal = padding.rdp, vertical = verticalPadding.rdp),
            verticalArrangement = RemoteArrangement.Center
        ) {
            if (!compact)
                BodyText(
                    stringResource(R.string.widget_week_label), colors.secondaryContent, 12, textWidth
                )
            TitleText(progress, colors, if (compact) 16 else TITLE_SP, textWidth)
            if (week.currentStreak > 0)
                RemoteRow(verticalAlignment = RemoteAlignment.CenterVertically) {
                    WidgetIcon(sharedR.drawable.ic_whatshot, colors.secondaryContent, sizeDp = 16)
                    RemoteBox(RemoteModifier.width(4.rdp))
                    BodyText(streak, colors.secondaryContent, sizeSp = 14, textWidth - 20)
                }
            if (showDays) {
                RemoteBox(RemoteModifier.weight(1f.rf))
                WeekDays(week, colors)
            }
        }
    }
}

@RemoteComposable
@Composable
private fun WeekDays(week: WeekProgress, colors: WidgetColors) {
    val locale = LocalConfiguration.current.locales[0]
    RemoteRow(
        modifier = RemoteModifier.fillMaxWidth(),
        horizontalArrangement = RemoteArrangement.SpaceBetween
    ) {
        repeat(DAYS_IN_WEEK) { index ->
            val day = week.weekStart.plusDays(index.toLong())
            val done = day in week.workoutDays
            RemoteBox(
                modifier = RemoteModifier
                    .size(DAY_SIZE_DP.rdp, DAY_SIZE_DP.rdp)
                    .roundedBackground(if (done) colors.accent else colors.track, DAY_SIZE_DP / 2f),
                contentAlignment = RemoteAlignment.Center
            ) {
                RemoteText(
                    text = day.dayOfWeek.initial(locale).rs,
                    color = when {
                        done -> colors.onAccent
                        day == week.today -> colors.content
                        else -> colors.secondaryContent
                    },
                    fontSize = 12.rsp,
                    fontWeight = if (day == week.today) RemoteFontWeight.Bold else RemoteFontWeight.Normal,
                    textAlign = RemoteTextAlign.Center
                )
            }
        }
    }
}

/**
 * The clickable parts of the content must not overlap: the player of Android 16 runs the actions of
 * all the ones below the finger, not just of the topmost.
 */
@RemoteComposable
@Composable
private fun WidgetContainer(
    colors: WidgetColors,
    content: @RemoteComposable @Composable () -> Unit
) {
    val context = LocalContext.current
    val radius = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        context.resources.run {
            getDimension(android.R.dimen.system_app_widget_background_radius) / displayMetrics.density
        }
    else 16f
    RemoteBox(
        modifier = RemoteModifier
            .fillMaxSize()
            .roundedBackground(colors.container, radius)
    ) { content() }
}

/**
 * The background modifiers that take a shape or a painter must not be used: they make the player of
 * Android 16 recurse until the launcher runs out of stack.
 */
private fun RemoteModifier.roundedBackground(color: RemoteColor, radiusDp: Float) =
    clip(RemoteRoundedCornerShape(radiusDp.rdp)).background(color)

/** Only an icon if [label] is null. */
@RemoteComposable
@Composable
private fun StartButton(colors: WidgetColors, label: String?) {
    val description = stringResource(R.string.start_workout)
    RemoteRow(
        modifier = RemoteModifier
            .height(BUTTON_HEIGHT_DP.rdp)
            .let { if (label == null) it.width(BUTTON_HEIGHT_DP.rdp) else it }
            .roundedBackground(colors.accent, radiusDp = BUTTON_HEIGHT_DP / 2f)
            .clickable(hostAction(START_ACTION_ID))
            .semantics(mergeDescendants = true) {
                role = RemoteRole.Button
                if (label == null) contentDescription = description.rs
            }
            .let { if (label == null) it else it.padding(horizontal = 16.rdp) },
        horizontalArrangement = RemoteArrangement.Center,
        verticalAlignment = RemoteAlignment.CenterVertically
    ) {
        WidgetIcon(sharedR.drawable.ic_play_arrow_filled, colors.onAccent, sizeDp = 24)
        if (label != null) {
            RemoteBox(RemoteModifier.width(8.rdp))
            BodyText(label, colors.onAccent, sizeSp = 14, weight = RemoteFontWeight.Medium)
        }
    }
}

@RemoteComposable
@Composable
private fun WidgetIcon(@DrawableRes icon: Int, color: RemoteColor, sizeDp: Int) {
    val painter = RemoteVectorPainter(RemoteImageVector.vectorResource(icon), color)
    RemoteCanvas(RemoteModifier.size(sizeDp.rdp, sizeDp.rdp)) { with(painter) { draw() } }
}

@RemoteComposable
@Composable
private fun TitleText(
    text: String,
    colors: WidgetColors,
    sizeSp: Int,
    maxWidthDp: Float,
    maxLines: Int = 1
) = BodyText(text, colors.content, sizeSp, maxWidthDp, maxLines, RemoteFontWeight.Medium)

@RemoteComposable
@Composable
private fun BodyText(
    text: String,
    color: RemoteColor,
    sizeSp: Int,
    maxWidthDp: Float = Float.MAX_VALUE,
    maxLines: Int = 1,
    weight: RemoteFontWeight = RemoteFontWeight.Normal
) = RemoteText(
    text = ellipsize(text, sizeSp, maxWidthDp * maxLines, LocalContext.current).rs,
    color = color,
    fontSize = sizeSp.rsp,
    fontWeight = weight,
    maxLines = maxLines,
    overflow = RemoteTextOverflow.Ellipsis
)

private fun textPaint(sizeSp: Int, context: Context) = TextPaint().apply {
    textSize = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat(), context.resources.displayMetrics
    )
    // the widest one in use
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

private fun fits(text: String, sizeSp: Int, widthDp: Float, context: Context) =
    textPaint(sizeSp, context).measureText(text) <= widthDp * context.resources.displayMetrics.density

/** The player of Android 16 cuts the text without an ellipsis. */
private fun ellipsize(text: String, sizeSp: Int, widthDp: Float, context: Context) =
    TextUtils.ellipsize(
        text,
        textPaint(sizeSp, context),
        widthDp * context.resources.displayMetrics.density,
        TextUtils.TruncateAt.END
    ).toString()

private fun weekProgressText(context: Context, week: WeekProgress) = context.resources
    .getQuantityString(R.plurals.widget_week_progress, week.target, week.workoutsDone, week.target)

private fun streakText(context: Context, week: WeekProgress) = context.resources
    .getQuantityString(R.plurals.widget_streak, week.currentStreak, week.currentStreak)

/** For screen readers, when the widget is drawn as a bitmap. */
fun widgetDescription(context: Context, widget: HomeWidget, state: WidgetState): String =
    when (widget) {
        HomeWidget.WEEK -> listOfNotNull(
            context.getString(R.string.widget_week_label),
            weekProgressText(context, state.week),
            streakText(context, state.week).takeIf { state.week.currentStreak > 0 }
        )
        HomeWidget.NEXT_WORKOUT -> when {
            state.workoutInProgress -> listOf(
                context.getString(R.string.widget_workout_in_progress),
                context.getString(R.string.resume)
            )
            state.nextWorkout != null -> listOf(
                context.getString(R.string.widget_next_workout_label),
                state.nextWorkout.name,
                context.resources.getQuantityString(
                    R.plurals.widget_exercises,
                    state.nextWorkout.exerciseNames.size,
                    state.nextWorkout.exerciseNames.size
                )
            )
            else -> listOf(
                context.getString(R.string.widget_no_plan),
                context.getString(R.string.widget_no_plan_info)
            )
        }
    }.joinToString(", ")
