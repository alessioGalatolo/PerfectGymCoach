package agdesigns.elevatefitness.presentation.screens.workout.components

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.presentation.screens.workout.WorkoutRecap
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.maybeKgToLb
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import agdesigns.elevatefitness.presentation.screens.common.OneHandedActionIndicator
import agdesigns.elevatefitness.presentation.screens.common.oneHandedAction
import agdesigns.elevatefitness.presentation.screens.common.rememberOneHandedAction
import androidx.wear.compose.material3.onehandedgesture.rememberOneHandedGestureConfiguration
import androidx.wear.compose.material3.onehandedgesture.oneHandedGesture
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureDefaults
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureScrollIndicator
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureScrollIndicatorState
import androidx.wear.compose.material3.onehandedgesture.OneHandedGesturePriority
import androidx.wear.compose.material3.onehandedgesture.OneHandedGestureAction
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.launch
import agdesigns.elevatefitness.presentation.screens.common.RoundedPolygonShape
import androidx.graphics.shapes.star
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.CornerRounding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.Fill
import agdesigns.elevatefitness.shared.R as sharedR
import kotlin.math.roundToInt

// points of the heart rate chart: enough for its shape, few enough for a small screen
private const val MAX_HEART_RATE_POINTS = 60
// below this many seconds of data the chart says nothing
private const val MIN_HEART_RATE_SECONDS = 10

/** "1:05:09" or "45:09". */
fun formatDuration(totalSecs: Long): String {
    val hours = totalSecs / 3600
    val minutes = (totalSecs % 3600) / 60
    val seconds = totalSecs % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}

/**
 * Shown when the workout is ended from the watch: what the watch measured right away, then
 * volume and records once the phone has saved the workout.
 */
@Composable
fun WorkoutRecapScreen(
    recap: WorkoutRecap,
    ambientMode: AmbientMode,
    onViewOnPhone: () -> Unit,
    onDone: () -> Unit,
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val phoneSummary = recap.phoneSummary
    val interactive = ambientMode is AmbientMode.Interactive
    // one-handed gesture: the primary one scrolls the recap down, then presses Done at the end
    val scope = rememberCoroutineScope()
    val scrollGesture = rememberOneHandedGestureConfiguration(
        action = OneHandedGestureAction.Primary,
        priority = OneHandedGesturePriority.Scrollable,
    )
    val scrollGestureIndicator = remember(scrollGesture) { OneHandedGestureScrollIndicatorState() }
    val doneAction = rememberOneHandedAction()
    val doneInteractionSource = remember { MutableInteractionSource() }
    val doneLabel = stringResource(R.string.done_icon)
    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onDone,
                interactionSource = doneInteractionSource,
                // only once the list cannot scroll further, so the button is fully visible
                modifier = Modifier.oneHandedAction(
                    doneAction,
                    label = doneLabel,
                    enabled = !listState.canScrollForward,
                    interactionSource = doneInteractionSource,
                    onGesture = onDone,
                ),
                colors = if (interactive)
                    ButtonDefaults.buttonColors()
                else
                    ButtonDefaults.outlinedButtonColors(),
                border = if (interactive) null
                    else ButtonDefaults.outlinedButtonBorder(true),
            ) {
                OneHandedActionIndicator(doneAction) {
                    Text(doneLabel)
                }
            }
        },
        scrollIndicator = {
            OneHandedGestureScrollIndicator(
                gestureConfiguration = scrollGesture,
                indicatorState = scrollGestureIndicator,
                scrollState = listState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        },
    ) { contentPadding ->
        ScalingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxSize()
                .oneHandedGesture(
                    gestureConfiguration = scrollGesture,
                    onGestureLabel = stringResource(R.string.scroll_down),
                    onGestureAvailable = {
                        scope.launch { scrollGestureIndicator.showIndicator() }
                    },
                    onGesture = { OneHandedGestureDefaults.scrollDown(listState) },
                ),
        ) {
            item {
                RecapHero(
                    durationSecs = phoneSummary?.durationSeconds ?: recap.durationSecs,
                    interactive = interactive,
                )
            }
            val sets = phoneSummary?.sets ?: recap.setsDone
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StatTile(
                        icon = sharedR.drawable.ic_repeat,
                        value = sets.toString(),
                        label = pluralStringResource(R.plurals.sets_label, sets),
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 10.dp, bottomStart = 10.dp, bottomEnd = 10.dp),
                        interactive = interactive,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        icon = sharedR.drawable.ic_fitness_center,
                        value = recap.exercisesDone.toString(),
                        label = pluralStringResource(R.plurals.exercises_label, recap.exercisesDone),
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 28.dp, bottomStart = 10.dp, bottomEnd = 10.dp),
                        interactive = interactive,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val volume = (phoneSummary?.volumeKg ?: recap.volumeKg).takeIf { it > 0f }
            if (volume != null || recap.calories != null) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (volume != null) {
                            StatTile(
                                icon = sharedR.drawable.ic_weight,
                                value = "%,d".format(maybeKgToLb(volume, recap.imperialSystem).roundToInt()),
                                label = stringResource(if (recap.imperialSystem) sharedR.string.lb else sharedR.string.kg),
                                container = MaterialTheme.colorScheme.tertiaryContainer,
                                content = MaterialTheme.colorScheme.onTertiaryContainer,
                                shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 28.dp, bottomEnd = 10.dp),
                                interactive = interactive,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (recap.calories != null) {
                            StatTile(
                                icon = sharedR.drawable.ic_local_fire_department,
                                value = recap.calories.roundToInt().toString(),
                                label = stringResource(R.string.kcal),
                                container = MaterialTheme.colorScheme.surfaceContainerHigh,
                                content = MaterialTheme.colorScheme.onSurface,
                                shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 10.dp, bottomEnd = 28.dp),
                                interactive = interactive,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            if (recap.averageHeartRate != null && recap.maxHeartRate != null) {
                item {
                    HeartRateCard(
                        average = recap.averageHeartRate,
                        max = recap.maxHeartRate,
                        heartRates = recap.heartRates,
                        interactive = interactive,
                    )
                }
            }
            if (recap.waitingForPhone) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.saving_on_phone),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            } else if (phoneSummary == null) {
                item {
                    Text(
                        stringResource(R.string.phone_summary_unavailable),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            if (phoneSummary != null) {
                val (records, otherAchievements) = phoneSummary.achievementsList.partition {
                    it.isPersonalRecord
                }
                if (records.isNotEmpty()) {
                    item {
                        ListSubHeader { Text(stringResource(R.string.personal_records)) }
                    }
                    items(records.size) { index ->
                        AchievementCard(records[index], sharedR.drawable.ic_trophy, highlighted = true, interactive = interactive)
                    }
                }
                if (otherAchievements.isNotEmpty()) {
                    item {
                        ListSubHeader { Text(stringResource(R.string.achievements)) }
                    }
                    items(otherAchievements.size) { index ->
                        AchievementCard(otherAchievements[index], sharedR.drawable.ic_workspace_premium, highlighted = false, interactive = interactive)
                    }
                }
            }
            item {
                FilledTonalButton(
                    onClick = onViewOnPhone,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    icon = { Icon(painterResource(sharedR.drawable.ic_mobile), contentDescription = null) },
                    label = { Text(stringResource(R.string.view_on_phone)) },
                )
            }
        }
    }
}

/** Cookie-shaped badge that springs in, the title and the duration in large numerals. */
@Composable
private fun RecapHero(durationSecs: Long?, interactive: Boolean) {
    val cookie = remember {
        RoundedPolygonShape(
            RoundedPolygon.star(
                numVerticesPerRadius = 9,
                innerRadius = 0.8f,
                rounding = CornerRounding(0.4f),
            )
        )
    }
    val scale = remember { Animatable(if (interactive) 0.4f else 1f) }
    val rotation = remember { Animatable(if (interactive) -60f else 0f) }
    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
        launch { rotation.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessVeryLow)) }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    rotationZ = rotation.value
                }
                .then(
                    if (interactive) Modifier.background(MaterialTheme.colorScheme.primary, cookie)
                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, cookie)
                ),
        ) {
            Icon(
                painterResource(sharedR.drawable.ic_check),
                contentDescription = null,
                tint = if (interactive) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(30.dp)
                    // keep the check upright while the badge spins
                    .graphicsLayer { rotationZ = -rotation.value },
            )
        }
        Text(
            stringResource(R.string.workout_complete),
            style = MaterialTheme.typography.titleMedium,
            color = if (interactive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (durationSecs != null) {
            Text(
                formatDuration(durationSecs),
                style = MaterialTheme.typography.numeralSmall,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StatTile(
    @DrawableRes icon: Int,
    value: String,
    label: String,
    container: Color,
    content: Color,
    shape: Shape,
    interactive: Boolean,
    modifier: Modifier = Modifier,
) {
    val tileModifier = if (interactive) Modifier.background(container, shape)
        else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    val color = if (interactive) content else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = modifier
            .then(tileModifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = color,
            maxLines = 1,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeartRateCard(average: Int, max: Int, heartRates: List<Int>, interactive: Boolean) {
    val shape = MaterialTheme.shapes.large
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (interactive) Modifier.background(MaterialTheme.colorScheme.surfaceContainer, shape)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(sharedR.drawable.ic_favorite_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(R.string.avg_max_bpm, average, max),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (heartRates.size >= MIN_HEART_RATE_SECONDS) {
            HeartRateChart(heartRates, interactive)
        }
    }
}

@Composable
private fun AchievementCard(
    achievement: Workout.AchievementSummary,
    @DrawableRes icon: Int,
    highlighted: Boolean,
    interactive: Boolean,
) {
    val container = if (highlighted) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.surfaceContainer
    val content = if (!interactive) MaterialTheme.colorScheme.onSurface
        else if (highlighted) MaterialTheme.colorScheme.onTertiaryContainer
        else MaterialTheme.colorScheme.onSurface
    val shape = MaterialTheme.shapes.extraLarge
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (interactive) Modifier.background(container, shape)
                else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            )
            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .background(
                    if (!interactive) Color.Transparent
                    else if (highlighted) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.secondaryContainer,
                    CircleShape
                ),
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (!interactive) MaterialTheme.colorScheme.onSurface
                    else if (highlighted) MaterialTheme.colorScheme.onTertiary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                achievement.title,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (achievement.subtitle.isNotBlank()) {
                Text(
                    achievement.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HeartRateChart(heartRates: List<Int>, interactive: Boolean) {
    val points = remember(heartRates) {
        // average consecutive seconds into at most MAX_HEART_RATE_POINTS buckets
        val bucket = (heartRates.size + MAX_HEART_RATE_POINTS - 1) / MAX_HEART_RATE_POINTS
        heartRates.chunked(bucket.coerceAtLeast(1)).map { it.average() }
    }
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(points) {
        modelProducer.runTransaction {
            lineSeries { series(points) }
        }
    }
    // ambient: a plain line, no colored fill
    val lineColor = if (interactive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberLineCartesianLayer(
                lineProvider = LineCartesianLayer.LineProvider.series(
                    listOf(
                        LineCartesianLayer.rememberLine(
                            fill = LineCartesianLayer.LineFill.single(Fill(lineColor)),
                            areaFill = if (interactive) LineCartesianLayer.AreaFill.single(
                                Fill(Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.4f), Color.Transparent)))
                            ) else null,
                        )
                    )
                ),
                // the data range: from 0 the heart rate would be a flat line at the top
                rangeProvider = CartesianLayerRangeProvider.Intrinsic,
            ),
        ),
        modelProducer = modelProducer,
        scrollState = rememberVicoScrollState(false),
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(top = 4.dp),
    )
}
