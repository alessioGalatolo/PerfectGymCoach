package agdesigns.elevatefitness.ui.screens.statistics

import agdesigns.elevatefitness.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ExerciseStatsDestination
import agdesigns.elevatefitness.ui.navigation.StatisticsDestination
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.MeanLineKey
import agdesigns.elevatefitness.ui.common.PillChart
import agdesigns.elevatefitness.ui.common.WorkoutFrequencyLabelsKey
import agdesigns.elevatefitness.ui.common.chartColors
import agdesigns.elevatefitness.ui.common.rememberHorizontalLine
import agdesigns.elevatefitness.utils.VolumeComparison
import agdesigns.elevatefitness.utils.getStickyHeader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.jaikeerthick.composable_graphs.composables.donut.DonutChart
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutChartStyle
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutChartType
import com.jaikeerthick.composable_graphs.composables.donut.style.DonutSliceType
import com.jaikeerthick.composable_graphs.composables.pie.PieChart
import com.jaikeerthick.composable_graphs.composables.pie.model.PieData
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import kotlinx.coroutines.flow.SharedFlow
import java.time.format.DateTimeFormatter
import agdesigns.elevatefitness.ui.common.ReadableContentMaxWidth
import agdesigns.elevatefitness.ui.common.isTwoColumn
import agdesigns.elevatefitness.ui.navigation.ExerciseStatsPane
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Statistics(
    navigator: DestinationsNavigator,
    refreshContentRequest: SharedFlow<Any>,
    viewModel: StatisticsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val highlightsTitle = stringResource(R.string.s_header1_highlights)
    var titleText by remember(highlightsTitle) { mutableStateOf(highlightsTitle) }

    // we want to have headers as top app bar titles, need listState
    val listState = rememberLazyListState()
    LaunchedEffect(refreshContentRequest) {
        refreshContentRequest.collect {
            if (it == StatisticsDestination) {
                // this refresh is for us
                listState.animateScrollToItem(0)
            }
        }
    }
    // (key, title) -> we start from MAX_VALUE to avoid conflicts with auto assigned keys
    val headers = listOf(
        stringResource(R.string.s_header0_statistics),
        stringResource(R.string.s_header1_highlights),
        stringResource(R.string.s_header2_volume_progress),
        stringResource(R.string.s_header3_workout_frequency),
        stringResource(R.string.s_header4_muscle_group_distribution),
        stringResource(R.string.s_header5_top_exercises),
        stringResource(R.string.s_header6_recent_personal_records),
        stringResource(R.string.s_header7_equipment_usage)
    )
    val stickyHeaders2Id = headers.mapIndexed { index, header ->
        Pair(header, Int.MAX_VALUE - index)
    }.toMap()
    val id2StickyHeader = stickyHeaders2Id.entries.associate { (k, v) -> v to k }
    var lastVisibleKey by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val topExercisesCardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
    val recentPRsCardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )
    // Monitor visibility changes
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo }
            .collect { layoutInfo ->
                getStickyHeader(
                    layoutInfo = layoutInfo,
                    id2StickyHeader = id2StickyHeader,
                    lastVisibleKey = lastVisibleKey
                ).also {
                    titleText = it.first ?: titleText
                    lastVisibleKey = it.second
                }
            }
    }
    val gridState = rememberLazyStaggeredGridState()
    LaunchedEffect(refreshContentRequest) {
        refreshContentRequest.collect {
            if (it == StatisticsDestination) gridState.animateScrollToItem(0)
        }
    }
    BoxWithConstraints {
        // Wide layout: sections in a staggered grid. More than one section is visible side by
        // side, so the app bar title doesn't follow the scroll position there.
        val wide = isTwoColumn
        val shownTitle = if (wide) headers[0] else titleText
        val atTop = if (wide) !gridState.canScrollBackward else titleText == headers[0]
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    title = {
                        Text(
                            text = shownTitle
                        )
                    },

                )
            }
        ) { innerPadding ->
            Column (
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .padding(start = innerPadding.calculateStartPadding(LocalLayoutDirection.current))
                    .padding(end = innerPadding.calculateEndPadding(LocalLayoutDirection.current)),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Time Frame Selector
                Box(
                    Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimeFrameSelector(
                        selectedTimeFrame = state.selectedTimeFrame,
                        onTimeFrameSelected = { timeFrame ->
                            titleText = headers[0]
                            viewModel.onEvent(StatisticsEvent.OnTimeFrameChanged(timeFrame))
                        }
                    )
                }
                // There are two loading components, this one shows when scrolled completely at the top
                // This displaces the list below. The other component instead overlaps with the list when
                // it is scrolled for a nicer effect
                AnimatedVisibility(
                    visible = state.isLoading && atTop,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ContainedLoadingIndicator()
                        Text(stringResource(state.progressTextRes))
                    }
                }
                val sections = mutableListOf<Pair<Int, @Composable () -> Unit>>()
                if (state.nonEmptyWorkouts) {
                    sections += 2 to @Composable {
                        var selectedValue by remember { mutableStateOf("") }
                        ElevatedCard(
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            if (selectedValue.isNotEmpty()) {
                                Text(
                                    stringResource(R.string.selected_value_i, selectedValue),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp)
                                    .padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Exercise.Muscle.entries.forEach { muscle ->
                                    FilterChip(
                                        selected = state.volumeMuscleFilter == muscle,
                                        onClick = {
                                            viewModel.onEvent(
                                                StatisticsEvent.OnVolumeMuscleFilterChanged(muscle)
                                            )
                                        },
                                        label = { Text(stringResource(muscle.muscleNameResource)) }
                                    )
                                }
                            }
                            PillChart(
                                modelProducer = state.volumeChartProducer,
                                markerValueFormatter = DefaultCartesianMarker.ValueFormatter.default(
                                    decimalCount = 2,
                                    suffix = if (state.useImperialSystem)
                                        stringResource(R.string.lb)
                                    else
                                        stringResource(R.string.kg)
                                ),
                                xValueFormatter = CartesianValueFormatter { _, value, _ ->
                                    val index = value.toInt()
                                        .coerceIn(0, state.volumeIndex2Date.keys.maxOrNull())
                                    state.volumeIndex2Date[index]?.format(
                                        DateTimeFormatter.ofPattern("MMM dd")
                                    )
                                        ?: value.toString() // fall back to value otherwise empty string will crash stuff
                                },
                                decorations = listOf(
                                    rememberHorizontalLine(
                                        MeanLineKey,
                                        stringResource(R.string.average)
                                    )
                                ),
                                modifier = Modifier.padding(8.dp),
                                scrollable = state.selectedTimeFrame == TimeFrame.ALL_TIME
                            )
                        }
                    }
                    sections += 3 to @Composable {
                        ElevatedCard(
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            PillChart(
                                state.frequencyChartProducer,
                                baseShape = MaterialTheme.shapes.small,
                                baseColor = MaterialTheme.colorScheme.tertiary,
                                xValueFormatter = CartesianValueFormatter { context, value, _ ->
                                    context.model.extraStore[WorkoutFrequencyLabelsKey]
                                        .getOrNull(value.toInt()) ?: ""
                                },
                                scrollable = true,
                                itemPlacer = remember { VerticalAxis.ItemPlacer.step(step = { 1.0 }) },
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    if (state.muscleGroupDistribution.isNotEmpty()) {
                        sections += 4 to @Composable {
                            ElevatedCard(
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                val pieData = state.muscleGroupDistribution.mapIndexed { index, pair ->
                                    PieData(
                                        label = stringResource(pair.first),
                                        value = pair.second,
                                        color = chartColors[index % chartColors.size]
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    PieChart(
                                        modifier = Modifier
                                            .height(150.dp)
                                            .wrapContentWidth()
                                            .weight(1f)
                                            .padding(8.dp),
                                        data = pieData
                                    )
                                    Spacer(Modifier.width(32.dp))
                                    Column {
                                        for (data in pieData) {
                                            Row {
                                                Icon(
                                                    Icons.Default.Circle,
                                                    stringResource(
                                                        R.string.circle_icon_colored,
                                                        data.color
                                                    ),
                                                    tint = data.color
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text("${data.label}: ${data.value.toInt()}%")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.topExercises.isNotEmpty()) {
                        sections += 5 to @Composable {
                            // NB: we don't use the lazy list version to avoid the groupedBy padding
                            GroupedCard(
                                colors = topExercisesCardColors,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                state.topExercises.forEach { exercise ->
                                    subCard(
                                        onClick = {
                                            navigator.navigate(ExerciseStatsDestination(exercise.exerciseId, ExerciseStatsPane.StatisticsDetail))
                                        }
                                    ) {
                                        ExerciseStatItem(
                                            exercise = exercise,
                                            useImperial = state.useImperialSystem
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (state.recentPRs.isNotEmpty()) {
                        sections += 6 to @Composable {
                            // NB: we don't use the lazy list version to avoid the groupedBy padding
                            GroupedCard(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                colors = recentPRsCardColors
                            ) {
                                state.recentPRs.forEach { pr ->
                                    subCard(
                                        onClick = {
                                            navigator.navigate(ExerciseStatsDestination(pr.exerciseId, ExerciseStatsPane.StatisticsDetail))
                                        }
                                    ) {
                                        PersonalRecordItem(
                                            pr = pr,
                                            useImperial = state.useImperialSystem
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (state.equipmentUsage.isNotEmpty()) {
                        sections += 7 to @Composable {
                                                            ElevatedCard(
                                                                modifier = Modifier.padding(horizontal = 16.dp)
                                                            ) {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(16.dp)
                                                                ) {
                                                                    DonutChart(
                                                                        modifier = Modifier
                            //                                        .fillMaxWidth()
                                                                            .height(150.dp)
                                                                            .weight(1f)
                                                                            .align(Alignment.CenterVertically),
                                                                        data = state.equipmentUsage.map { it.second },
                                                                        type = DonutChartType.Normal,
                                                                        style = DonutChartStyle(sliceType = DonutSliceType.Rounded),
                                                                    )
                                                                    Spacer(Modifier.width(32.dp))
                                                                    Column(Modifier.align(Alignment.CenterVertically)) {
                                                                        for (nameDataPair in state.equipmentUsage) {
                                                                            Row {
                                                                                Icon(
                                                                                    Icons.Default.Circle,
                                                                                    stringResource(
                                                                                        R.string.circle_icon_colored,
                                                                                        nameDataPair.second.color
                                                                                    ),
                                                                                    tint = nameDataPair.second.color
                                                                                )
                                                                                Spacer(Modifier.width(8.dp))
                                                                                Text(
                                                                                    "${stringResource(nameDataPair.first)}: ${nameDataPair.second.value.toInt()}",
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                        }
                    }
                }
                Box {
                    if (wide) {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Adaptive(400.dp),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalItemSpacing = 16.dp
                        ) {
                            item(
                                key = stickyHeaders2Id[headers[1]],
                                span = StaggeredGridItemSpan.FullLine
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    StatisticsSectionHeader(headers[1])
                                    OverviewCards(
                                        totalWorkouts = state.totalWorkouts,
                                        totalVolume = state.totalVolume,
                                        avgDuration = state.avgWorkoutDuration,
                                        totalCalories = state.totalCalories,
                                        avgCalories = state.avgCalories,
                                        currentStreak = state.currentStreak,
                                        longestStreak = state.longestStreak,
                                        useImperial = state.useImperialSystem,
                                        volumeComparison = state.volumeComparison,
                                        wide = true
                                    )
                                }
                            }
                            sections.forEach { (headerIndex, content) ->
                                item(key = stickyHeaders2Id[headers[headerIndex]]) {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        StatisticsSectionHeader(headers[headerIndex])
                                        content()
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Overview Cards
                            item(stickyHeaders2Id[headers[1]]) {
                                StatisticsSectionHeader(headers[1])
                            }
                            item {
                                OverviewCards(
                                    totalWorkouts = state.totalWorkouts,
                                    totalVolume = state.totalVolume,
                                    avgDuration = state.avgWorkoutDuration,
                                    totalCalories = state.totalCalories,
                                    avgCalories = state.avgCalories,
                                    currentStreak = state.currentStreak,
                                    longestStreak = state.longestStreak,
                                    useImperial = state.useImperialSystem,
                                    volumeComparison = state.volumeComparison,
                                    wide = false
                                )
                            }
                            sections.forEach { (headerIndex, content) ->
                                item(stickyHeaders2Id[headers[headerIndex]]) {
                                    StatisticsSectionHeader(headers[headerIndex])
                                }
                                item { content() }
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
                        AnimatedVisibility(
                            visible = state.isLoading && !atTop,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ContainedLoadingIndicator()
                                Text(stringResource(state.progressTextRes))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatisticsSectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp)
            .fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimeFrameSelector(
    selectedTimeFrame: TimeFrame,
    onTimeFrameSelected: (TimeFrame) -> Unit
) {
    // TODO: this feels like will be getting a wrapper in compose eventually...
    Row(
        Modifier
            .widthIn(max = ReadableContentMaxWidth)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        TimeFrame.entries.forEachIndexed { index, timeFrame ->
            val modifier = if (timeFrame == selectedTimeFrame)
                Modifier.weight(1f + ButtonGroupDefaults.ExpandedRatio) // expanded
            else Modifier.weight(1f)

            ToggleButton(
                checked = timeFrame == selectedTimeFrame,
                onCheckedChange = { onTimeFrameSelected(timeFrame) },
                modifier = modifier,
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                shapes =
                    when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        TimeFrame.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
            ) {
                Text(stringResource(timeFrame.displayResource), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun OverviewCards(
    totalWorkouts: Int,
    totalVolume: Double,
    avgDuration: Long,
    totalCalories: Double,
    avgCalories: Double,
    currentStreak: Int,
    longestStreak: Int,
    useImperial: Boolean,
    volumeComparison: VolumeComparison? = null,
    wide: Boolean = false,
) {
    // TODO: add comparisons also to workout recap
    val comparisonSubtitle = volumeComparison?.let {
        val countStr = if (it.count % 1f < 0.05f) it.count.toInt().toString()
                       else "%.1f".format(it.count)
        "${stringResource(R.string.volume_comparison_text)} ≈ $countStr ${stringResource(it.nameResId)}"
    }
    val volume: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.total_volume),
            value = "${totalVolume.toInt()} ${if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)}",
            icon = Icons.Default.Scale,
            iconColor = MaterialTheme.colorScheme.secondary,
            containerColor = Color(0xFFD0E8FF), // pastel blue
            modifier = Modifier.weight(if (wide) 2f else 1f),
            subtitle = comparisonSubtitle,
            subtitleIcon = volumeComparison?.icon
        )
    }
    val workouts: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.total_workouts),
            value = totalWorkouts.toString(),
            icon = Icons.Default.FitnessCenter,
            iconColor = MaterialTheme.colorScheme.primary,
            containerColor = Color(0xFFD0F0C0), // pastel green
            modifier = Modifier.weight(1f)
        )
    }
    val duration: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.avg_duration),
            value = "${avgDuration / 60}m",
            icon = Icons.Default.Timer,
            iconColor = MaterialTheme.colorScheme.tertiary,
            containerColor = Color(0xFFEADCF8), // pastel purple
            modifier = Modifier.weight(1f)
        )
    }
    val avgCal: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.avg_calories),
            value = "${avgCalories.toInt()}",
            icon = Icons.Default.LocalFireDepartment,
            iconColor = Color(0xFFFF6B35),
            containerColor = Color(0xFFFFD6D6), // reuse pastel pink/red
            modifier = Modifier.weight(1f)
        )
    }
    val totalCal: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.calories),
            value = "${totalCalories.toInt()} kcal",
            icon = Icons.Default.LocalFireDepartment,
            iconColor = Color(0xFFFF6B35),
            containerColor = Color(0xFFFFD6D6), // pastel pink/red
            modifier = Modifier.weight(1f)
        )
    }
    val bestStreak: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.best_streak),
            value = stringResource(R.string.streak_in_weeks, longestStreak),
            icon = Icons.Default.EmojiEvents,
            iconColor = Color(0xFFFFD700),
            containerColor = Color(0xFFFFF5BA), // pastel yellow
            modifier = Modifier.weight(1f)
        )
    }
    val currentStreakCard: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.current_streak),
            value = stringResource(R.string.streak_in_weeks, currentStreak),
            icon = Icons.Default.Whatshot,
            iconColor = Color(0xFFFF9500),
            containerColor = Color(0xFFFFF5BA), // reuse pastel yellow
            modifier = Modifier.weight(1f)
        )
    }
    val rows = if (wide) listOf(
        listOf(volume, workouts, duration),
        listOf(avgCal, totalCal, bestStreak, currentStreakCard)
    ) else listOf(
        listOf(volume),
        listOf(workouts, duration),
        listOf(avgCal, totalCal),
        listOf(bestStreak, currentStreakCard)
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.close_content_padding))
    ) {
        rows.forEach { cards ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimensionResource(R.dimen.screen_edge_padding)),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cards.forEach { it() }
            }
        }
    }
}


@Composable
private fun MetricCard(
    title: String,
    value: String,
    containerColor: Color,
    icon: ImageVector,
    iconColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleIcon: ImageVector? = null
) {
    Card(
        modifier.wrapContentHeight(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = containerColor.copy(0.5f)  // alpha fixes bad visibility in dark mode
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .heightIn(min = 68.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.Black.copy(alpha = 0.6f),
                    fontWeight = FontWeight.Bold
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Black.copy(alpha = 0.45f),
                        )
                        if (subtitleIcon != null) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = subtitleIcon,
                                contentDescription = null,
                                tint = Color.Black.copy(alpha = 0.45f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseStatItem(
    exercise: ExerciseStats,
    useImperial: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = exercise.exerciseName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = pluralStringResource(
                    R.plurals.sets_total,
                    exercise.timesPerformed,
                    exercise.timesPerformed,
                    exercise.totalVolume.toInt(),
                    if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "${exercise.maxWeight.toInt()} ${if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun PersonalRecordItem(
    pr: PersonalRecord,
    useImperial: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pr.exerciseName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = pr.date.format(DateTimeFormatter.ofPattern("MMM dd")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "${pr.weight.toInt()} ${if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)} × ${pr.reps}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}