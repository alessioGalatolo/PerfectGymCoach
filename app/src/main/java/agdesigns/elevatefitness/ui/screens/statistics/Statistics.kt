package agdesigns.elevatefitness.ui.screens.statistics

import agdesigns.elevatefitness.ui.common.verticalScrollbar
import agdesigns.elevatefitness.utils.formatMonthDay
import agdesigns.elevatefitness.utils.formatDecimals
import agdesigns.elevatefitness.utils.muscleNameResource
import agdesigns.elevatefitness.ui.common.PieSlice
import agdesigns.elevatefitness.ui.common.SimplePieChart
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.ui.common.ConnectedToggleButtonGroup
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
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import kotlinx.coroutines.flow.SharedFlow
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
import dev.zacsweers.metrox.viewmodel.metroViewModel
import agdesigns.elevatefitness.shared.toLocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Statistics(
    navigator: DestinationsNavigator,
    refreshContentRequest: SharedFlow<Any>,
    viewModel: StatisticsViewModel = metroViewModel()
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
                        Text(stringResource(state.loadingStep.labelRes))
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
                                        shapes = FilterChipDefaults.shapes(),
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
                                    state.volumeIndex2Date[index]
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
                                    stringResource(pair.first.muscleNameResource) to PieSlice(
                                        value = pair.second,
                                        color = chartColors[index % chartColors.size]
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    SimplePieChart(
                                        modifier = Modifier
                                            .height(150.dp)
                                            .wrapContentWidth()
                                            .weight(1f)
                                            .padding(8.dp),
                                        slices = pieData.map { it.second }
                                    )
                                    Spacer(Modifier.width(32.dp))
                                    Column {
                                        for ((label, slice) in pieData) {
                                            Row {
                                                Icon(
                                                    painterResource(sharedR.drawable.ic_circle_filled),
                                                    null, // legend dot: the text names the slice
                                                    tint = slice.color
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text("$label: ${slice.value.toInt()}%")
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
                            val equipmentSlices = state.equipmentUsage.mapIndexed { index, (equipment, count) ->
                                equipment to PieSlice(
                                    value = count.toFloat(),
                                    color = chartColors[index % chartColors.size]
                                )
                            }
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
                                                                    SimplePieChart(
                                                                        modifier = Modifier
                            //                                        .fillMaxWidth()
                                                                            .height(150.dp)
                                                                            .weight(1f)
                                                                            .align(Alignment.CenterVertically),
                                                                        slices = equipmentSlices.map { it.second },
                                                                        holeFraction = 0.6f,
                                                                    )
                                                                    Spacer(Modifier.width(32.dp))
                                                                    Column(Modifier.align(Alignment.CenterVertically)) {
                                                                        for (nameDataPair in equipmentSlices) {
                                                                            Row {
                                                                                Icon(
                                                                                    painterResource(sharedR.drawable.ic_circle_filled),
                                                                                    null, // legend dot: the text names the slice
                                                                                    tint = nameDataPair.second.color
                                                                                )
                                                                                Spacer(Modifier.width(8.dp))
                                                                                Text(
                                                                                    "${stringResource(nameDataPair.first.equipmentNameResource)}: ${nameDataPair.second.value.toInt()}",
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
                            modifier = Modifier.fillMaxSize()
                                .verticalScrollbar(gridState),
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
                            modifier = Modifier.fillMaxSize()
                                .verticalScrollbar(listState),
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
                                Text(stringResource(state.loadingStep.labelRes))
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
    ConnectedToggleButtonGroup(
        options = TimeFrame.entries,
        selected = selectedTimeFrame,
        onSelect = onTimeFrameSelected,
        label = { stringResource(it.labelRes) },
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        modifier = Modifier
            .widthIn(max = ReadableContentMaxWidth)
            .padding(horizontal = 8.dp),
    )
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
                       else formatDecimals(it.count, 1)
        "${stringResource(R.string.volume_comparison_text)} ≈ $countStr ${stringResource(it.nameResId)}"
    }
    val volume: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.total_volume),
            value = "${totalVolume.toInt()} ${if (useImperial) stringResource(R.string.lb) else stringResource(R.string.kg)}",
            icon = sharedR.drawable.ic_weight,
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
            icon = sharedR.drawable.ic_fitness_center,
            iconColor = MaterialTheme.colorScheme.primary,
            containerColor = Color(0xFFD0F0C0), // pastel green
            modifier = Modifier.weight(1f)
        )
    }
    val duration: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.avg_duration),
            value = "${avgDuration / 60}m",
            icon = sharedR.drawable.ic_schedule,
            iconColor = MaterialTheme.colorScheme.tertiary,
            containerColor = Color(0xFFEADCF8), // pastel purple
            modifier = Modifier.weight(1f)
        )
    }
    val avgCal: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.avg_calories),
            value = "${avgCalories.toInt()}",
            icon = sharedR.drawable.ic_local_fire_department,
            iconColor = Color(0xFFFF6B35),
            containerColor = Color(0xFFFFD6D6), // reuse pastel pink/red
            modifier = Modifier.weight(1f)
        )
    }
    val totalCal: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.calories),
            value = "${totalCalories.toInt()} kcal",
            icon = sharedR.drawable.ic_local_fire_department,
            iconColor = Color(0xFFFF6B35),
            containerColor = Color(0xFFFFD6D6), // pastel pink/red
            modifier = Modifier.weight(1f)
        )
    }
    val bestStreak: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.best_streak),
            value = stringResource(R.string.streak_in_weeks, longestStreak),
            icon = sharedR.drawable.ic_trophy,
            iconColor = Color(0xFFFFD700),
            containerColor = Color(0xFFFFF5BA), // pastel yellow
            modifier = Modifier.weight(1f)
        )
    }
    val currentStreakCard: @Composable RowScope.() -> Unit = {
        MetricCard(
            title = stringResource(R.string.current_streak),
            value = stringResource(R.string.streak_in_weeks, currentStreak),
            icon = sharedR.drawable.ic_whatshot,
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
    @DrawableRes icon: Int,
    iconColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes subtitleIcon: Int? = null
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
                    painter = painterResource(icon),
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
                                painter = painterResource(subtitleIcon),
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
                text = pr.date.toLocalDate().formatMonthDay(),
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

private val TimeFrame.labelRes: Int
    get() = when (this) {
        TimeFrame.WEEK -> R.string.timeframes_week
        TimeFrame.MONTH -> R.string.timeframes_month
        TimeFrame.YEAR -> R.string.timeframes_year
        TimeFrame.ALL_TIME -> R.string.timeframes_all_time
    }

private val StatisticsLoadingStep.labelRes: Int
    get() = when (this) {
        StatisticsLoadingStep.GENERIC -> R.string.stats_loading_generic
        StatisticsLoadingStep.FILTERING -> R.string.stats_loading_filtering
        StatisticsLoadingStep.COMPUTING -> R.string.stats_loading_computing
        StatisticsLoadingStep.CALCULATING -> R.string.stats_loading_calculating
        StatisticsLoadingStep.SUMMING -> R.string.stats_loading_summing
        StatisticsLoadingStep.COUNTING -> R.string.stats_loading_counting
        StatisticsLoadingStep.COMPUTING_MUSCLE -> R.string.stats_loading_computing_muscle
        StatisticsLoadingStep.DERIVING -> R.string.stats_loading_deriving
        StatisticsLoadingStep.PRS -> R.string.stats_loading_prs
        StatisticsLoadingStep.EQUIPMENT -> R.string.stats_loading_equipment
        StatisticsLoadingStep.DONE -> R.string.stats_loading_done
    }
