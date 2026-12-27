package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.BuildConfig
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.WearActivity
import agdesigns.elevatefitness.shared.grpc.Workout
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.remote.creation.compose.action.RemoteAction
import androidx.compose.remote.creation.compose.action.rememberPendingIntentAction
import androidx.compose.remote.creation.compose.capture.RemoteImageVector
import androidx.compose.remote.creation.compose.capture.vectorResource
import androidx.compose.remote.creation.compose.layout.RemoteAlignment
import androidx.compose.remote.creation.compose.layout.RemoteArrangement
import androidx.compose.remote.creation.compose.layout.RemoteBox
import androidx.compose.remote.creation.compose.layout.RemoteColumn
import androidx.compose.remote.creation.compose.layout.RemoteComposable
import androidx.compose.remote.creation.compose.layout.RemoteRow
import androidx.compose.remote.creation.compose.modifier.RemoteModifier
import androidx.compose.remote.creation.compose.modifier.background
import androidx.compose.remote.creation.compose.modifier.clickable
import androidx.compose.remote.creation.compose.modifier.fillMaxHeight
import androidx.compose.remote.creation.compose.modifier.fillMaxSize
import androidx.compose.remote.creation.compose.modifier.fillMaxWidth
import androidx.compose.remote.creation.compose.modifier.width
import androidx.compose.remote.creation.compose.state.RemoteColor
import androidx.compose.remote.creation.compose.state.rdp
import androidx.compose.remote.creation.compose.state.rf
import androidx.compose.remote.creation.compose.state.rs
import androidx.compose.remote.creation.compose.text.RemoteTextOverflow
import androidx.compose.remote.creation.compose.text.RemoteTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.glance.wear.AssociateWithGlanceWearWidget
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.GlanceWearWidgetService
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.WearWidgetDocument
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.wear.compose.remote.material3.RemoteCompactButton
import androidx.wear.compose.remote.material3.RemoteIcon
import androidx.wear.compose.remote.material3.RemoteIconButton
import androidx.wear.compose.remote.material3.RemoteIconButtonDefaults
import androidx.wear.compose.remote.material3.RemoteMaterialTheme
import androidx.wear.compose.remote.material3.RemoteText
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.today

private const val START_PROGRAM_HOST = "startprogram"

@AssociateWithGlanceWearWidget(WorkoutWidget::class)
class WorkoutWidgetService : GlanceWearWidgetService() {
    override val widget: GlanceWearWidget = WorkoutWidget()
}

/** The upcoming workout of the plan and the progress of the week, as last sent by the phone. */
class WorkoutWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(
        context: Context,
        params: WearWidgetParams
    ): WearWidgetData {
        val data = readWidgetData(context)
        data?.let { scheduleWeekEndUpdate(context, it.weekEnd) }
        val isSmall = params.containerType == ContainerInfo.CONTAINER_TYPE_SMALL
        return WearWidgetDocument(
            background = {
                RemoteBox(
                    RemoteModifier
                        .fillMaxSize()
                        .background(RemoteMaterialTheme.colorScheme.surfaceContainer)
                )
            }
        ) {
            WorkoutWidgetContent(data, isSmall)
        }
    }
}

@RemoteComposable
@Composable
private fun WorkoutWidgetContent(data: Workout.WidgetData?, isSmall: Boolean) {
    val inProgress = data?.workoutInProgress == true
    val hasNext = data != null && data.nextProgramId != 0L
    // home follows the workout in progress, or offers to resume it
    val openApp = rememberPendingIntentAction { activityIntent(it, programId = null) }
    val start = if (inProgress || !hasNext) openApp
    else rememberPendingIntentAction { activityIntent(it, data.nextProgramId) }

    val label = stringResource(
        if (inProgress) R.string.widget_workout_in_progress else R.string.widget_next
    )
    val title = when {
        inProgress -> stringResource(R.string.widget_resume)
        hasNext -> data.nextProgramName
        else -> stringResource(R.string.widget_no_workout)
    }
    val detail = when {
        inProgress -> null
        hasNext -> pluralStringResource(
            R.plurals.widget_exercises, data.exerciseNamesCount, data.exerciseNamesCount
        )
        else -> stringResource(R.string.widget_no_workout_info)
    }

    RemoteBox(
        modifier = RemoteModifier.fillMaxSize(),
        contentAlignment = RemoteAlignment.Center
    ) {
        // the button of the small one is only an icon, it is described in full
        if (isSmall) SmallContent(
            label,
            title,
            stringResource(
                if (inProgress) R.string.resume_workout else R.string.start_workout_title
            ),
            openApp,
            start.takeIf { inProgress || hasNext }
        )
        else LargeContent(
            // the button already says resume
            title = if (inProgress) label else title,
            detail = detail,
            week = data?.takeIf { hasNext }?.let {
                stringResource(
                    R.string.widget_week_progress, it.workoutsDone(today()), it.weeklyTarget
                )
            },
            startLabel = stringResource(
                if (inProgress) R.string.widget_resume else R.string.widget_start
            ),
            open = openApp,
            start = start.takeIf { inProgress || hasNext }
        )
    }
}

// the clickable parts do not overlap: older players run the actions of all of them
@RemoteComposable
@Composable
private fun SmallContent(
    label: String,
    title: String,
    startLabel: String,
    open: RemoteAction,
    start: RemoteAction?
) {
    RemoteRow(
        modifier = RemoteModifier.fillMaxSize(),
        verticalAlignment = RemoteAlignment.CenterVertically
    ) {
        RemoteColumn(
            modifier = RemoteModifier.weight(1f.rf).fillMaxHeight().clickable(open),
            verticalArrangement = RemoteArrangement.Center
        ) {
            WidgetText(label, secondaryColor, RemoteMaterialTheme.typography.labelSmall)
            WidgetText(title, primaryColor, RemoteMaterialTheme.typography.titleMedium)
        }
        if (start != null) {
            RemoteBox(RemoteModifier.width(8.rdp))
            RemoteIconButton(
                onClick = start,
                colors = RemoteIconButtonDefaults.filledIconButtonColors()
            ) {
                StartIcon(startLabel)
            }
        }
    }
}

@RemoteComposable
@Composable
private fun LargeContent(
    title: String,
    detail: String?,
    week: String?,
    startLabel: String,
    open: RemoteAction,
    start: RemoteAction?
) {
    RemoteColumn(modifier = RemoteModifier.fillMaxSize()) {
        RemoteColumn(
            modifier = RemoteModifier.weight(1f.rf).fillMaxWidth().clickable(open),
            verticalArrangement = RemoteArrangement.Center
        ) {
            WidgetText(title, primaryColor, RemoteMaterialTheme.typography.titleMedium)
            val info = listOfNotNull(detail, week).joinToString(" · ")
            if (info.isNotEmpty())
                WidgetText(
                    info,
                    secondaryColor,
                    RemoteMaterialTheme.typography.bodySmall,
                    maxLines = if (start == null) 2 else 1
                )
        }
        if (start != null) {
            // a full size button leaves no space for the text
            RemoteCompactButton(
                onClick = start,
                modifier = RemoteModifier.fillMaxWidth(),
                icon = { StartIcon(contentDescription = null) }
            ) {
                RemoteText(
                    startLabel.rs,
                    style = RemoteMaterialTheme.typography.labelSmall.regularWidth(),
                    maxLines = 1,
                    overflow = RemoteTextOverflow.Ellipsis
                )
            }
        }
    }
}

private val primaryColor: RemoteColor
    @RemoteComposable @Composable get() = RemoteMaterialTheme.colorScheme.onSurface
private val secondaryColor: RemoteColor
    @RemoteComposable @Composable get() = RemoteMaterialTheme.colorScheme.onSurfaceVariant

@RemoteComposable
@Composable
private fun StartIcon(contentDescription: String?) = RemoteIcon(
    imageVector = RemoteImageVector.vectorResource(sharedR.drawable.ic_play_arrow_filled),
    contentDescription = contentDescription?.rs
)

@RemoteComposable
@Composable
private fun WidgetText(text: String, color: RemoteColor, style: RemoteTextStyle, maxLines: Int = 1) =
    RemoteText(
        text = text.rs,
        color = color,
        style = style.regularWidth(),
        maxLines = maxLines,
        overflow = RemoteTextOverflow.Ellipsis
    )

/**
 * The styles of the theme are for a wide and spaced font. Only newer versions of the watch apply it, and
 * there the text looks stretched and less of it fits.
 */
private fun RemoteTextStyle.regularWidth() =
    copy(letterSpacing = null, fontVariationSettings = null)

/** Opens the app, which then starts [programId] on the phone if given. */
private fun activityIntent(context: Context, programId: Long?): PendingIntent {
    val intent = Intent(context, WearActivity::class.java)
    if (programId != null)
        intent.setAction(Intent.ACTION_VIEW)
            .setData("${BuildConfig.WEAR_SCHEME}://$START_PROGRAM_HOST/$programId".toUri())
    return PendingIntent.getActivity(
        context,
        0, // different programs are different intents
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}

/** The program the widget asked to start with [intent], null if it is for something else. */
fun programToStart(intent: Intent): Long? = intent.data
    ?.takeIf { it.scheme == BuildConfig.WEAR_SCHEME && it.authority == START_PROGRAM_HOST }
    ?.pathSegments?.firstOrNull()?.toLongOrNull()
