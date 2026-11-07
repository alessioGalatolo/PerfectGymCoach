package agdesigns.elevatefitness.ui.screens.statistics

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.ui.common.MeanLineKey
import agdesigns.elevatefitness.ui.common.PillChart
import agdesigns.elevatefitness.ui.common.ReadableContentMaxWidth
import agdesigns.elevatefitness.ui.common.TrendLineChart
import agdesigns.elevatefitness.ui.common.chartColors
import agdesigns.elevatefitness.ui.common.compactDecimalFormatter
import agdesigns.elevatefitness.ui.common.heroImage
import agdesigns.elevatefitness.ui.common.isTwoColumn
import agdesigns.elevatefitness.ui.common.readableContentWidth
import agdesigns.elevatefitness.ui.common.rememberHorizontalLine
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.screens.statistics.ExerciseStatsEvent.ChangeOneRepMaxFormula
import agdesigns.elevatefitness.ui.screens.workout.components.HistoricRecord
import agdesigns.elevatefitness.utils.OneRepMaxFormula
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.jaikeerthick.composable_graphs.composables.donut.DonutChart
import com.jaikeerthick.composable_graphs.composables.donut.model.DonutData
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutChartStyle
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutChartType
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutSliceType
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import kotlinx.coroutines.launch
import kotlin.math.abs
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private const val NAME_KEY = "name"
// padding of the content of the section cards
private val CardPadding = 16.dp
// charts have their own internal margins around the axis labels
private val ChartPadding = 8.dp

/** Sections of the page */
private enum class Section(@StringRes val labelRes: Int) {
    OVERVIEW(R.string.es_section_overview),
    PROGRESS(R.string.es_section_progress),
    VOLUME(R.string.es_section_volume),
    REP_RANGES(R.string.es_section_rep_ranges),
    HISTORY(R.string.es_header7_history);

    val key: String get() = "section_$name"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExerciseStats(
    navigator: DestinationsNavigator,
    exerciseId: Long,
    viewModel: ExerciseStatsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(exerciseId) {
        viewModel.onEvent(ExerciseStatsEvent.StartRetrievingData(exerciseId))
    }

    val unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    BoxWithConstraints {
        val wide = isTwoColumn
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            topBar = {
                TopAppBar(
                    title = {
                        // hand the exercise name over to the app bar as soon as the big title
                        // starts sliding under it (rather than after it has fully disappeared)
                        val showName by remember {
                            derivedStateOf {
                                val name = listState.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.key == NAME_KEY }
                                if (name == null) listState.firstVisibleItemIndex > 0
                                else name.offset < -name.size / 3
                            }
                        }
                        AnimatedVisibility(
                            showName,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 }
                        ) {
                            Text(
                                state.exercise?.name.orEmpty(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { navigator.navigateUp() },
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.go_back_icon)
                            )
                        }
                    },
                    modifier = Modifier.clickable {
                        scope.launch { listState.animateScrollToItem(0) }
                    }
                )
            }
        ) { innerPadding ->
            val exercise = state.exercise ?: return@Scaffold
            val hasRecords = state.exerciseRecords.isNotEmpty()
            val hasSessions = state.perSessionIndex2Date.isNotEmpty()
            val hasVolume = state.indices2dates.isNotEmpty() || state.volumeMonthIndex2Date.isNotEmpty()
            val hasRepRanges = state.repRangeCounts.values.any { it > 0 }

            val sections = buildList {
                add(Section.OVERVIEW)
                if (hasSessions) add(Section.PROGRESS)
                if (hasVolume) add(Section.VOLUME)
                if (hasRepRanges) add(Section.REP_RANGES)
                add(Section.HISTORY)
            }
            // each row is one lazy item; charts go side by side on wide screens
            val rows: List<List<Section>> = buildList {
                add(listOf(Section.OVERVIEW))
                val charts = sections.filter { it != Section.OVERVIEW && it != Section.HISTORY }
                if (wide) addAll(charts.chunked(2)) else charts.forEach { add(listOf(it)) }
                add(listOf(Section.HISTORY))
            }
            val edge = dimensionResource(R.dimen.screen_edge_padding)

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    bottom = innerPadding.calculateBottomPadding() +
                            dimensionResource(R.dimen.screen_edge_padding)
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "hero") {
                    AsyncImage(
                        exercise.image,
                        stringResource(R.string.exercise_image),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .heroImage()
                            .padding(bottom = 4.dp)
                            .clip(AbsoluteRoundedCornerShape(0.dp, 0.dp, 12.dp, 12.dp))
                    )
                }
                item(key = NAME_KEY) {
                    Text(
                        exercise.name,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.headlineLargeEmphasized,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = edge)
                    )
                }
                if (!hasRecords) {
                    item {
                        Text(
                            stringResource(R.string.empty_history),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    return@LazyColumn
                }
                rows.forEach { row ->
                    item(key = row.first().key) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(edge),
                            // single sections (and the history below) share the same readable width
                            modifier = if (row.size == 1 && row.first() != Section.OVERVIEW)
                                Modifier.readableContentWidth().padding(horizontal = edge)
                            else Modifier.fillMaxWidth().padding(horizontal = edge)
                        ) {
                            row.forEach { section ->
                                Column(Modifier.weight(1f)) {
                                    SectionTitle(stringResource(section.labelRes))
                                    when (section) {
                                        Section.OVERVIEW -> OverviewTiles(state, unit, wide)
                                        Section.PROGRESS -> ProgressCard(
                                            state = state,
                                            unit = unit,
                                            onFormulaChange = { viewModel.onEvent(ChangeOneRepMaxFormula(it)) }
                                        )
                                        Section.VOLUME -> VolumeCard(state, unit)
                                        Section.REP_RANGES -> RepRangesCard(state.repRangeCounts)
                                        Section.HISTORY -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
                items(state.exerciseRecords) { record ->
                    HistoricRecord(
                        record,
                        state.imperialSystem,
                        modifier = Modifier
                            .readableContentWidth()
                            .padding(horizontal = edge),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    // same style as the section headers in the profile screen
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = dimensionResource(R.dimen.screen_edge_padding))
            .padding(bottom = dimensionResource(R.dimen.header_to_content_padding))
    )
}

@Composable
private fun OverviewTiles(state: ExerciseStatsState, unit: String, wide: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tiles = listOf(
        StatTile(
            Icons.Default.CalendarMonth, stringResource(R.string.es_sessions),
            state.totalSessions.toString(), colors.secondaryContainer, colors.onSecondaryContainer
        ),
        StatTile(
            Icons.Default.EmojiEvents, stringResource(R.string.es_personal_best),
            "%.1f %s".format(state.personalBestWeight, unit), colors.tertiaryContainer, colors.onTertiaryContainer
        ),
        StatTile(
            Icons.Default.Scale, stringResource(R.string.es_total_volume),
            "%,.0f %s".format(state.totalVolume, unit), colors.surfaceContainerHighest, colors.onSurface
        ),
        StatTile(
            Icons.Default.FitnessCenter, stringResource(R.string.es_best_1rm),
            "%.1f %s".format(state.bestOneRepMax, unit), colors.primaryContainer, colors.onPrimaryContainer
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(if (wide) 4 else 2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile -> ExerciseStatCard(tile, Modifier.weight(1f)) }
            }
        }
    }
}

private class StatTile(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val containerColor: Color,
    val contentColor: Color,
)

@Composable
private fun ExerciseStatCard(tile: StatTile, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = tile.containerColor,
            contentColor = tile.contentColor
        ),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(tile.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                tile.value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProgressCard(
    state: ExerciseStatsState,
    unit: String,
    onFormulaChange: (OneRepMaxFormula) -> Unit,
) {
    var metric by rememberSaveable { mutableStateOf(ProgressMetric.ONE_REP_MAX) }
    val values = state.progressValues[metric].orEmpty()
    val metricUnit = if (metric.isWeight) " $unit" else ""
    fun format(value: Float) = "%.1f".format(value).removeSuffix(".0").removeSuffix(",0") + metricUnit

    // records are sorted newest first; add the year when it's not obvious
    val firstSessionDate = remember(state.exerciseRecords) {
        state.exerciseRecords.lastOrNull()?.date?.let { date ->
            val pattern = if (date.year == ZonedDateTime.now().year) "d MMM" else "d MMM yyyy"
            date.format(DateTimeFormatter.ofPattern(pattern))
        }.orEmpty()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = CardPadding)
                .padding(top = CardPadding)
        ) {
            ProgressMetric.entries.forEach {
                FilterChip(
                    selected = metric == it,
                    onClick = { metric = it },
                    label = { Text(stringResource(it.labelRes)) }
                )
            }
        }
        if (values.isNotEmpty()) {
            val latest = values.last()
            Column(Modifier.padding(horizontal = CardPadding).padding(top = 8.dp)) {
                Text(
                    stringResource(R.string.es_last_session),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    format(latest),
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (values.size > 1) {
                    val delta = latest - values.first()
                    val (icon, color) = when {
                        abs(delta) < 0.05f -> Icons.AutoMirrored.Filled.TrendingFlat to MaterialTheme.colorScheme.onSurfaceVariant
                        delta > 0 -> Icons.AutoMirrored.Filled.TrendingUp to MaterialTheme.colorScheme.primary
                        else -> Icons.AutoMirrored.Filled.TrendingDown to MaterialTheme.colorScheme.error
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(
                                R.string.es_change_since,
                                (if (delta >= 0) "+" else "") + format(delta),
                                firstSessionDate
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = color
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.es_best_value, format(values.max())),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        val sessionValueFormatter = remember(state.perSessionIndex2Date) {
            CartesianValueFormatter { _, value, _ ->
                // blank labels crash vico
                state.perSessionIndex2Date[value.toInt()] ?: value.toInt().toString()
            }
        }
        val markerFormatter = remember(metricUnit) {
            DefaultCartesianMarker.ValueFormatter.default(decimalCount = 1, suffix = metricUnit)
        }
        Crossfade(metric, label = "progress metric") { shownMetric ->
            TrendLineChart(
                modelProducer = state.progressProducers.getValue(shownMetric),
                xValueFormatter = sessionValueFormatter,
                markerValueFormatter = markerFormatter,
                modifier = Modifier
                    .height(240.dp)
                    .padding(ChartPadding)
            )
        }
        AnimatedVisibility(metric == ProgressMetric.ONE_REP_MAX) {
            OneRepMaxFormulaSelector(
                selected = state.oneRepMaxFormula,
                onSelect = onFormulaChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardPadding)
                    .padding(bottom = CardPadding)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OneRepMaxFormulaSelector(
    selected: OneRepMaxFormula,
    onSelect: (OneRepMaxFormula) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected.displayName,
            onValueChange = { },
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            label = { Text(stringResource(R.string._1rm_calculation_method)) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
        )
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.exposedDropdownSize()
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(0, 1),
                interactionSource = remember { MutableInteractionSource() },
            ) {
                OneRepMaxFormula.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.displayName, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        },
                        trailingIcon = if (selected == option) {
                            { Icon(Icons.Default.CheckCircle, null) }
                        } else null,
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                        selected = selected == option,
                        shapes = MenuDefaults.itemShapes(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VolumeCard(state: ExerciseStatsState, unit: String) {
    val hasMonthly = state.indices2dates.isNotEmpty()
    val hasRecent = state.volumeMonthIndex2Date.isNotEmpty()
    var recent by rememberSaveable { mutableStateOf(!hasMonthly) }
    val showRecent = (recent && hasRecent) || !hasMonthly

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        if (hasMonthly && hasRecent) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                modifier = Modifier
                    .widthIn(max = ReadableContentMaxWidth)
                    .padding(horizontal = CardPadding)
                    .padding(top = CardPadding)
            ) {
                listOf(false to R.string.es_volume_by_month, true to R.string.es_volume_last_30_days)
                    .forEachIndexed { index, (isRecent, label) ->
                        ToggleButton(
                            checked = showRecent == isRecent,
                            onCheckedChange = { recent = isRecent },
                            modifier = Modifier.weight(1f),
                            colors = ToggleButtonDefaults.toggleButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                            shapes = if (index == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                            else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        ) {
                            Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
            }
        }
        val markerFormatter = remember(unit) {
            DefaultCartesianMarker.ValueFormatter.default(decimalCount = 0, suffix = " $unit")
        }
        val meanLine = rememberHorizontalLine(MeanLineKey, stringResource(R.string.average))
        Crossfade(showRecent, label = "volume range") { isRecent ->
            // NB: derived from isRecent and not showRecent, the outgoing chart of the crossfade
            // must keep its own labels (otherwise it gets asked for indices that don't exist)
            val labels = if (isRecent) state.volumeMonthIndex2Date else state.indices2dates
            val xValueFormatter = remember(labels) {
                CartesianValueFormatter { _, value, _ ->
                    val index = value.toInt()
                    // "May 2026" doesn't fit below a column, put the year on its own line.
                    // Fall back to the index, blank labels crash vico
                    labels[index]?.replaceFirst(' ', '\n') ?: index.toString()
                }
            }
            PillChart(
                modelProducer = if (isRecent) state.volumeProgressionMonthProducer
                else state.volumeProgressionAllProducer,
                // daily columns over a month need to be thinner to stay readable
                thickness = if (isRecent) 12.dp else 25.dp,
                xValueFormatter = xValueFormatter,
                yValueFormatter = compactDecimalFormatter,
                markerValueFormatter = markerFormatter,
                decorations = listOf(meanLine),
                scrollable = !isRecent,
                // "MMM yyyy" and "d MMM" labels are wider than a column
                xLabelSpacing = 2,
                modifier = Modifier
                    .height(240.dp)
                    .padding(ChartPadding)
            )
        }
    }
}

@Composable
private fun RepRangesCard(counts: Map<RepRange, Int>) {
    val total = counts.values.sum().coerceAtLeast(1)
    val ranges = RepRange.entries.mapIndexed { index, range ->
        Triple(range, counts[range] ?: 0, chartColors[index % chartColors.size])
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(CardPadding)
        ) {
            DonutChart(
                data = ranges.filter { it.second > 0 }.map { (_, count, color) ->
                    DonutData(value = count.toFloat(), color = color)
                },
                type = DonutChartType.Normal,
                style = DonutChartStyle(thickness = 22.dp, sliceType = DonutSliceType.Rounded),
                modifier = Modifier
                    .size(132.dp)
                    .padding(4.dp)
            )
            Spacer(Modifier.width(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ranges.forEach { (range, count, color) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(range.labelRes), style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${pluralStringResource(R.plurals.es_n_sets, count, count)} · ${count * 100 / total}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        Text(
            stringResource(R.string.es_rep_ranges_caption),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = CardPadding)
                .padding(bottom = CardPadding)
        )
    }
}
