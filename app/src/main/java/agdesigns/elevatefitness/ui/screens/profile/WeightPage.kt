package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.BodyWeight
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.ui.common.HealthConnectPermissionsDialog
import agdesigns.elevatefitness.ui.common.TrendLineChart
import agdesigns.elevatefitness.ui.common.formatWeight
import agdesigns.elevatefitness.ui.common.lazyGroupedCard
import agdesigns.elevatefitness.ui.common.readableContentPadding
import agdesigns.elevatefitness.utils.BodyWeightTrend
import agdesigns.elevatefitness.utils.DailyWeight
import agdesigns.elevatefitness.utils.bodyWeightTrend
import agdesigns.elevatefitness.utils.dailyWeights
import agdesigns.elevatefitness.utils.plus
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs

// more points than this can't be told apart, the list below has them all
private const val MAX_CHART_POINTS = 365

internal fun LocalDate.localized(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** Chart and list of the body weights, lazy: with a smart scale there can be thousands. */
@Composable
internal fun WeightPage(
    state: ProfileState,
    viewModel: ProfileViewModel,
    innerPadding: PaddingValues
) {
    val history = state.weightHistory
    val dailyWeights = remember(history) { dailyWeights(history).takeLast(MAX_CHART_POINTS) }
    var toDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    history.firstOrNull { it.bodyWeightId == toDelete }?.let { bodyWeight ->
        DeleteWeightDialog(
            bodyWeight = bodyWeight,
            state = state,
            onConfirm = {
                toDelete = null
                viewModel.onEvent(ProfileEvent.DeleteWeight(bodyWeight.bodyWeightId))
            },
            onDismiss = { toDelete = null }
        )
    }
    val cardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )
    BoxWithConstraints {
        LazyColumn(
            contentPadding = readableContentPadding(maxWidth, innerPadding.plus(PaddingValues(16.dp))),
            modifier = Modifier.fillMaxSize()
        ) {
            if (dailyWeights.size >= 2) {
                item {
                    Card(
                        colors = cardColors,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(8.dp)) {
                            bodyWeightTrend(history)?.let {
                                Text(
                                    weightTrendText(it, state.imperialSystem),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                            WeightChart(dailyWeights, state.imperialSystem)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                item {
                    Text(
                        stringResource(R.string.weight_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
            if (state.canImportPastWeights) {
                item {
                    ImportPastWeightsCard(
                        onResult = { viewModel.onEvent(ProfileEvent.PastWeightsPermissionResult) }
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
            lazyGroupedCard(colors = cardColors) {
                history.asReversed().forEach { bodyWeight ->
                    subCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    formatWeight(bodyWeight.weight.toDouble(), state.imperialSystem),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    bodyWeight.date.toLocalDate().localized(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // there is always a current weight
                            if (history.size > 1) {
                                IconButton(onClick = { toDelete = bodyWeight.bodyWeightId }) {
                                    Icon(
                                        painterResource(sharedR.drawable.ic_delete),
                                        stringResource(
                                            R.string.weight_delete_description,
                                            bodyWeight.date.toLocalDate().localized()
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportPastWeightsCard(onResult: () -> Unit) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) {
        onResult()
    }
    // the permission is explained before Health Connect asks for it
    var showPermissionsDialog by rememberSaveable { mutableStateOf(false) }
    if (showPermissionsDialog) {
        HealthConnectPermissionsDialog(
            onConfirm = { request ->
                showPermissionsDialog = false
                permissionLauncher.launch(request.permissions(context))
            },
            onDismiss = { showPermissionsDialog = false },
            pastWeightsOnly = true
        )
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.weight_import_info),
                style = MaterialTheme.typography.bodyMedium
            )
            FilledTonalButton(
                onClick = { showPermissionsDialog = true },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.End)
            ) {
                Text(stringResource(R.string.weight_import_title))
            }
        }
    }
}

@Composable
private fun DeleteWeightDialog(
    bodyWeight: BodyWeight,
    state: ProfileState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weight_delete_title)) },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.weight_delete_text,
                        formatWeight(bodyWeight.weight.toDouble(), state.imperialSystem),
                        bodyWeight.date.toLocalDate().localized()
                    )
                )
                if (state.healthConnectWeightSync) {
                    Text(
                        stringResource(R.string.weight_delete_health_connect),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
        }
    )
}

@Composable
private fun WeightChart(weights: List<DailyWeight>, imperialSystem: Boolean) {
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(weights, imperialSystem) {
        modelProducer.runTransaction {
            lineSeries {
                series(weights.indices.toList(), weights.map { maybeKgToLb(it.weight, imperialSystem) })
            }
        }
    }
    val dateFormatter = remember(weights) {
        val pattern = DateTimeFormatter.ofPattern("d MMM")
        CartesianValueFormatter { _, value, _ ->
            // blank labels crash vico
            weights.getOrNull(value.toInt())?.date?.format(pattern) ?: value.toInt().toString()
        }
    }
    val unit = " " + stringResource(if (imperialSystem) R.string.lb else R.string.kg)
    TrendLineChart(
        modelProducer = modelProducer,
        xValueFormatter = dateFormatter,
        markerValueFormatter = remember(unit) {
            DefaultCartesianMarker.ValueFormatter.default(decimalCount = 1, suffix = unit)
        },
        modifier = Modifier.height(240.dp)
    )
}

/** E.g., "−1.2 kg since 26 Nov 2026" */
@Composable
internal fun weightTrendText(trend: BodyWeightTrend, imperialSystem: Boolean): String {
    val since = trend.since.localized()
    // smaller changes are shown as 0
    if (abs(trend.change) < 0.05f) return stringResource(R.string.weight_trend_stable, since)
    val change = formatWeight(abs(trend.change).toDouble(), imperialSystem)
    return stringResource(
        if (trend.change > 0) R.string.weight_trend_up else R.string.weight_trend_down,
        change,
        since
    )
}

/** Small line without axes, the text next to it says the same. */
@Composable
internal fun WeightSparkline(points: List<DailyWeight>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val stroke = 2.dp.toPx()
        val radius = 3.dp.toPx()
        val firstDate = points.first().date
        val days = ChronoUnit.DAYS.between(firstDate, points.last().date).coerceAtLeast(1)
        val min = points.minOf { it.weight }
        val range = points.maxOf { it.weight } - min
        val offsets = points.map {
            Offset(
                x = radius + (size.width - 2 * radius) * ChronoUnit.DAYS.between(firstDate, it.date) / days,
                y = if (range == 0f) size.height / 2
                    else radius + (size.height - 2 * radius) * (1 - (it.weight - min) / range)
            )
        }
        val path = Path().apply {
            moveTo(offsets.first().x, offsets.first().y)
            offsets.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, radius, offsets.last())
    }
}
