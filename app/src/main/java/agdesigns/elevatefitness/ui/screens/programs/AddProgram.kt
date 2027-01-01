package agdesigns.elevatefitness.ui.screens.programs

import agdesigns.elevatefitness.ui.common.NavigateUpButton
import agdesigns.elevatefitness.ui.common.verticalScrollbar
import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseAndInfo
import agdesigns.elevatefitness.ui.common.ContextMenu
import agdesigns.elevatefitness.ui.common.contextMenu
import agdesigns.elevatefitness.ui.common.rememberContextMenuState
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.data.db.entity.WorkoutProgramRename
import agdesigns.elevatefitness.data.db.entity.WorkoutProgramReorder
import agdesigns.elevatefitness.utils.getPlanDisplayName
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.ui.navigation.AddProgramExerciseDestination
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.WorkoutDestination
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.common.IconAndLabel
import agdesigns.elevatefitness.ui.common.IconsWithOverflow
import agdesigns.elevatefitness.ui.common.InsertNameDialog
import agdesigns.elevatefitness.ui.common.workoutKey
import agdesigns.elevatefitness.ui.common.SharedElementType
import agdesigns.elevatefitness.ui.common.WorkoutCard
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.android.awaitFrame
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import agdesigns.elevatefitness.ui.common.readableContentPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import agdesigns.elevatefitness.utils.PlanAiSummary
import agdesigns.elevatefitness.ui.common.OnDeviceAiFeedback
import agdesigns.elevatefitness.ui.common.OnDeviceAiMissingModelCard
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import dev.zacsweers.metrox.viewmodel.metroViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun SharedTransitionScope.AddProgram(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    planId: Long,
    openDialogNow: Boolean = false,
    viewModel: ProgramsViewModel = metroViewModel()
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(planId) {
        viewModel.onEvent(ProgramsEvent.InitProgramView(planId))
    }
    // the model can only be used in the foreground, so writing the summary may have failed before
    LifecycleResumeEffect(planId) {
        viewModel.onEvent(ProgramsEvent.EnsureAiSummary(planId))
        onPauseOrDispose {}
    }
    val haptic = LocalHapticFeedback.current

    InsertNameDialog(
        prompt = stringResource(R.string.new_program_prompt),
        dialogueIsOpen = state.openAddProgramDialog,
        toggleDialog = { viewModel.onEvent(ProgramsEvent.ToggleAddProgramDialog) },
        insertName = { programName ->
            viewModel.onEvent(ProgramsEvent.AddProgram(WorkoutProgram(
                extPlanId = planId,
                name = programName,
                orderInWorkoutPlan = state.programs.size
            ))) }
    )
    // rename program
    InsertNameDialog(
        prompt = stringResource(R.string.rename_program_prompt),
        dialogueIsOpen = state.openChangeNameDialog,
        toggleDialog = { viewModel.onEvent(ProgramsEvent.ToggleChangeNameDialog()) },
        oldName = state.programs.firstOrNull {
            it.programId == state.programToBeChanged
        }?.name?.let { getProgramDisplayName(it)},
        insertName = { viewModel.onEvent(ProgramsEvent.RenameProgram(
            WorkoutProgramRename(
                programId = state.programToBeChanged,
                name = it
            )
        )) }
    )
    val openDialog = rememberSaveable { mutableStateOf(openDialogNow) }
    LaunchedEffect(openDialog.value) {
        if (openDialog.value){
            awaitFrame()
            awaitFrame()
            viewModel.onEvent(ProgramsEvent.ToggleAddProgramDialog)
            openDialog.value = false
        }
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(
        rememberTopAppBarState()
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                title = {
                    Text(
                        getPlanDisplayName(state.planName)
                    )
                },
                navigationIcon = {
                    NavigateUpButton { navigator.navigateUp() }
                },
                scrollBehavior = scrollBehavior
            )
        }, floatingActionButton = {
            MediumFloatingActionButton (
                onClick = {
                    viewModel.onEvent(ProgramsEvent.ToggleAddProgramDialog)
                },
            ) {
                Icon(
                    painterResource(sharedR.drawable.ic_add),
                    contentDescription = stringResource(R.string.add_program),
                    modifier = Modifier.size(FloatingActionButtonDefaults.MediumIconSize)
                )
            }
        }, content = { innerPadding ->
            if (state.programs.isEmpty()) {
                // if you have no programs
                EmptyScreenInfo(
                    sharedR.drawable.ic_description,
                    titleRes = R.string.empty_no_programs,
                    subtitleRes = R.string.empty_home_program
                )
            } else {
                // if you have some programs
                var isDragging by remember { mutableStateOf(false) }
                val listState = rememberLazyListState()
                val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
                    // only programs can be reordered (e.g. not the AI summary card)
                    if (from.key !is Long || to.key !is Long) return@rememberReorderableLazyListState
                    val toIndex = state.programs.find { it.programId == to.key }!!.orderInWorkoutPlan
                    val fromIndex = state.programs.find { it.programId == from.key }!!.orderInWorkoutPlan
                    while (viewModel.reorderCompleted.tryReceive().isSuccess);

                    viewModel.onEvent(ProgramsEvent.ReorderProgram(listOf(
                        WorkoutProgramReorder(
                            from.key as Long,
                            toIndex
                        ),
                        WorkoutProgramReorder(
                            to.key as Long,
                            fromIndex
                        )
                    )))
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    while (viewModel.reorderCompleted.receive()) {
                        // check reorder completed
                        if (state.programs.find { it.programId == from.key }!!.orderInWorkoutPlan == toIndex &&
                            state.programs.find { it.programId == to.key }!!.orderInWorkoutPlan == fromIndex
                        )
                            break
                    }
                }
                BoxWithConstraints {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                            .verticalScrollbar(listState, innerPadding),
                        contentPadding = readableContentPadding(maxWidth, innerPadding)
                    ) {
                        if (state.aiSummary != null || state.isGeneratingAiSummary) {
                            item(key = "ai_summary") {
                                PlanAiSummaryCard(
                                    summary = state.aiSummary,
                                    isGenerating = state.isGeneratingAiSummary,
                                    partialSummary = state.partialAiSummary,
                                    personality = state.aiPersonality,
                                    onRegenerate = { viewModel.onEvent(ProgramsEvent.RegenerateAiSummary) },
                                    onPersonalityChange = { viewModel.onEvent(ProgramsEvent.SetAiPersonality(it)) },
                                    onDisable = { viewModel.onEvent(ProgramsEvent.DisableAi) },
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        // not together with the other one, e.g. while the feature checks the model
                        state.missingAiModel?.takeIf { state.aiSummary == null && !state.isGeneratingAiSummary }?.let { missingModel ->
                            item(key = "ai_missing_model") {
                                OnDeviceAiMissingModelCard(
                                    title = stringResource(R.string.plan_ai_summary_title),
                                    missingModel = missingModel,
                                    onDownload = { viewModel.onEvent(ProgramsEvent.DownloadAiModel) },
                                    onDisable = { viewModel.onEvent(ProgramsEvent.DisableAi) },
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        itemsIndexed(items = state.programs, key = { _, it -> it.programId }) { index, programEntry ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column (horizontalAlignment = Alignment.CenterHorizontally){
                                    LabelTooltip(stringResource(R.string.move_program_up_info)) {
                                        IconButton(onClick = {
                                            viewModel.onEvent(ProgramsEvent.ReorderProgram(listOf(
                                                WorkoutProgramReorder(programEntry.programId, programEntry.orderInWorkoutPlan-1),
                                                WorkoutProgramReorder(state.programs[index-1].programId, programEntry.orderInWorkoutPlan)
                                            )))
                                        }, enabled = index > 0) {
                                            Icon(painterResource(sharedR.drawable.ic_arrow_upward),
                                                stringResource(R.string.move_program_up_info)
                                            )
                                        }
                                    }
                                    Text(stringResource(R.string.day), fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic)
                                    Text("${programEntry.orderInWorkoutPlan+1}",
                                        fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic)
                                    LabelTooltip(stringResource(R.string.move_program_down_info)) {
                                        IconButton(onClick = {
                                            viewModel.onEvent(ProgramsEvent.ReorderProgram(listOf(
                                                WorkoutProgramReorder(programEntry.programId, programEntry.orderInWorkoutPlan+1),
                                                WorkoutProgramReorder(state.programs[index+1].programId, programEntry.orderInWorkoutPlan)
                                            ))) }, enabled = index+1 < state.programs.size) {
                                            Icon(painterResource(sharedR.drawable.ic_arrow_downward),
                                                stringResource(R.string.move_program_down_info)
                                            )
                                        }
                                    }
                                }
                                val interactionSource = remember { MutableInteractionSource() }
                                val contextMenuState = rememberContextMenuState()
                                val menuItems: @Composable (ProgramExerciseAndInfo?) -> List<IconAndLabel> = { currentExercise ->
                                    listOf(
                                    IconAndLabel(
                                        sharedR.drawable.ic_play_circle,
                                        stringResource(R.string.start_workout),
                                        onClick = {
                                            navigator.navigate(
                                                WorkoutDestination(
                                                    programId = programEntry.programId,
                                                    previewExercise = currentExercise
                                                )
                                            )
                                        }
                                    ),
                                    IconAndLabel(
                                        sharedR.drawable.ic_edit,
                                        stringResource(R.string.edit),
                                        onClick = {
                                            navigator.navigate(
                                                AddProgramExerciseDestination(
                                                    programName = programEntry.name,
                                                    programId = programEntry.programId
                                                )
                                            )
                                        }
                                    ),
                                    IconAndLabel(
                                        sharedR.drawable.ic_drive_file_rename_outline,
                                        stringResource(R.string.rename),

                                    ) {
                                        viewModel.onEvent(
                                            ProgramsEvent.ToggleChangeNameDialog(
                                                programEntry.programId
                                            )
                                        )
                                    },
                                    IconAndLabel(
                                        sharedR.drawable.ic_content_copy,
                                        stringResource(R.string.duplicate),
                                    ) {
                                        viewModel.onEvent(
                                            ProgramsEvent.DuplicateProgram(
                                                programEntry.programId
                                            )
                                        )
                                    },
                                    IconAndLabel(
                                        sharedR.drawable.ic_delete,
                                        stringResource(R.string.delete),
                                    ) {
                                        viewModel.onEvent(ProgramsEvent.DeleteProgram(programEntry.programId))
                                    }
                                )
                                }
                                ReorderableItem(
                                    reorderableState,
                                    key = programEntry.programId,
                                    modifier = Modifier.contextMenu(contextMenuState)
                                ) {
                                    ContextMenu(
                                        contextMenuState,
                                        menuItems(state.exercisesAndInfo[programEntry.programId]?.firstOrNull())
                                    )
                                    WorkoutCard(
                                        navigator = navigator,
                                        showCompact = isDragging,
                                        program = programEntry,
                                        exercises = state.exercisesAndInfo[programEntry.programId]
                                            ?: emptyList(),
                                        onCardClick = {
                                            navigator.navigate(
                                                AddProgramExerciseDestination(
                                                    programName = programEntry.name,
                                                    programId = programEntry.programId
                                                )
                                            )
                                        },
                                        interactionSource = interactionSource,
                                        cardModifier = Modifier
                                            .longPressDraggableHandle(
                                                onDragStarted = {
                                                    isDragging = true
                                                    haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                                },
                                                onDragStopped = {
                                                    isDragging = false
                                                    haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                                },
                                                interactionSource = interactionSource
                                            )
                                            .padding(end = 16.dp)
                                            .sharedBounds(
                                                sharedContentState = rememberSharedContentState(
                                                    workoutKey(SharedElementType.Bounds, programEntry.programId)
                                                ),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                boundsTransform = { _, _ ->
                                                    MotionScheme.expressive().slowSpatialSpec()
                                                }
                                            ),
                                        imageModifier = Modifier
                                            .sharedBounds(
                                                sharedContentState =
                                                    rememberSharedContentState(
                                                        workoutKey(SharedElementType.Image, programEntry.programId)
                                                    ),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.medium),
                                                boundsTransform = { _, _ ->
                                                    MotionScheme.expressive().slowSpatialSpec()
                                                }
                                            )
                                            .graphicsLayer(
                                                shape = MaterialTheme.shapes.medium,
                                                clip = true
                                            ),
                                        // bounds, not element: the Workout title is a different text and style
                                        exerciseModifier = Modifier
                                            .sharedBounds(
                                                sharedContentState = rememberSharedContentState(
                                                    workoutKey(SharedElementType.Title, programEntry.programId)
                                                ),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                boundsTransform = { _, _ ->
                                                    MotionScheme.expressive().slowSpatialSpec()
                                                },
                                                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                                zIndexInOverlay = 1f
                                            ),
                                        trailingIcons = { currentExercise ->
                                            IconsWithOverflow(contents = menuItems(currentExercise))
                                        }
                                    )
                                }
                            }
                        }
                        item{
                            var finalSpacerSize = 80.dp + 16.dp // large fab size + its padding FIXME: not hardcode
                            finalSpacerSize += 8.dp
                            Spacer(Modifier.height(finalSpacerSize))
                        }
                    }
                }
            }
        })
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlanAiSummaryCard(
    summary: PlanAiSummary?,
    isGenerating: Boolean,
    partialSummary: String?,
    personality: Int,
    onRegenerate: () -> Unit,
    onPersonalityChange: (Int) -> Unit,
    onDisable: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val canExpand = !isGenerating && summary != null && summary.guidelines.isNotEmpty()
    Card(
        onClick = { if (canExpand) expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(sharedR.drawable.ic_auto_awesome), contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.plan_ai_summary_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (canExpand) {
                    Icon(
                        painterResource(if (expanded) sharedR.drawable.ic_expand_less else sharedR.drawable.ic_expand_more),
                        contentDescription = stringResource(
                            if (expanded) R.string.plan_ai_summary_hide_guidelines
                            else R.string.plan_ai_summary_show_guidelines
                        )
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (isGenerating || summary == null) {
                // still generating (or generating again)
                if (partialSummary != null) {
                    Text(partialSummary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(32.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.plan_ai_summary_generating),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                if (summary.summary.isNotBlank()) {
                    Text(summary.summary, style = MaterialTheme.typography.bodyMedium)
                }
                AnimatedVisibility(
                    expanded && canExpand,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
                ) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.plan_ai_summary_guidelines),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.height(4.dp))
                        summary.guidelines.forEach { guideline ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text("•", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(8.dp))
                                Text(guideline, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OnDeviceAiFeedback(
                    personality = personality,
                    onRegenerate = onRegenerate,
                    onPersonalityChange = onPersonalityChange,
                    onDisable = onDisable
                )
            }
        }
    }
}
