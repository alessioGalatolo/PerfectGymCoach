package agdesigns.elevatefitness.ui.screens.program_exercises

import agdesigns.elevatefitness.ui.common.NavigateUpButton
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.ui.navigation.ViewExercisesDestination
import agdesigns.elevatefitness.ui.common.Shortcut
import agdesigns.elevatefitness.ui.common.OnShortcut
import agdesigns.elevatefitness.ui.common.verticalScrollbar
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.ProgramExerciseReorder
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ExercisesByMuscleDestination
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.common.SharedElementGeneralKeys
import agdesigns.elevatefitness.ui.common.sharedContentEnabled
import agdesigns.elevatefitness.utils.isMultiPaneLayout
import agdesigns.elevatefitness.ui.screens.program_exercises.components.PermanentModificationsCard
import agdesigns.elevatefitness.ui.screens.program_exercises.components.ProgramExerciseCard
import agdesigns.elevatefitness.utils.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import sh.calvin.reorderable.rememberReorderableLazyListState
import agdesigns.elevatefitness.ui.common.readableContentPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import dev.zacsweers.metrox.viewmodel.metroViewModel


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun SharedTransitionScope.AddProgramExercise(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    programName: String,
    programId: Long,
    viewModel: ProgramExercisesViewModel = metroViewModel()
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(programId) {
        viewModel.onEvent(ProgramExercisesEvent.GetProgramExercises(programId))
    }
    val haptic = LocalHapticFeedback.current
    val multiPane = isMultiPaneLayout()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val listState = rememberLazyListState()
    val reorderableLazyListState = rememberReorderableLazyListState(listState) { from, to ->
        val toIndex = state.programExercises.find { it.programExerciseId == to.key }!!.orderInProgram
        val fromIndex = state.programExercises.find { it.programExerciseId == from.key }!!.orderInProgram
        Log.d("AddProgramExercise", "Reorder from: $fromIndex to $toIndex")
        while (viewModel.reorderCompleted.tryReceive().isSuccess);
        viewModel.onEvent(
            ProgramExercisesEvent.ReorderExercises(
                listOf(
                    ProgramExerciseReorder(
                        from.key as Long,
                        toIndex
                    ),
                    ProgramExerciseReorder(
                        to.key as Long,
                        fromIndex
                    )
                )
            )
        )
        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        while (viewModel.reorderCompleted.receive()) {
            // check reorder completed
            if (state.programExercises.find { it.programExerciseId == from.key }!!.orderInProgram == toIndex &&
                state.programExercises.find { it.programExerciseId == to.key }!!.orderInProgram == fromIndex
            )
                break
        }
    }
    OnShortcut(Shortcut.SEARCH) {
        navigator.navigate(
            ViewExercisesDestination(
                programName = programName,
                programId = programId,
                muscleOrdinal = Exercise.Muscle.EVERYTHING.ordinal,
                focusSearch = true,
            )
        )
    }
    val expandedFab by remember { derivedStateOf { !listState.isScrollInProgress } }
    val dragStarted = rememberSaveable { mutableStateOf(false) }

    /*
    If user is coming back from a screen with a transition and tries to go back rapidly
    the old screen will flash. This feels like a bug for compose to solve but until then,
    we disallow going back until the transition is finished

    EDIT: seems to be better with nav3
     */
//    val running = this@AddProgramExercise.isTransitionActive
//    BackHandler(enabled = running) { }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                title = { Text(getProgramDisplayName(programName)) },
                navigationIcon = {
                    NavigateUpButton { navigator.navigateUp() }
                },
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                text = {
                    Text(stringResource(R.string.search_and_add_exercise))
                },
                icon = {
                    Icon(
                        painterResource(sharedR.drawable.ic_search),
                        // the text is hidden when the FAB is collapsed
                        contentDescription = if (expandedFab) null
                            else stringResource(R.string.search_and_add_exercise),
                    )
                },
                expanded = expandedFab,
                onClick = {
                    navigator.navigate(
                        ExercisesByMuscleDestination(
                            programName = programName,
                            programId = programId
                        )
                    )
                },
                modifier = Modifier.sharedBounds(
                    rememberSharedContentState(
                        SharedElementGeneralKeys.FAB_TO_VIEW,
                        // on multi-pane layouts ExercisesByMuscle opens in another pane while
                        // this FAB stays on screen, so there is nothing to transform
                        sharedContentEnabled(!multiPane)
                    ),
                    animatedVisibilityScope,
                    boundsTransform = BoundsTransform { _, _ ->
                        MotionScheme.expressive().slowSpatialSpec()
                    }
                )
            )
        }, content = { innerPadding ->
            if (state.programExercises.isEmpty()) {
                // if you have no exercises
                EmptyScreenInfo(
                    sharedR.drawable.ic_fitness_center,
                    titleRes = R.string.empty_exercises,
                    subtitleRes = R.string.empty_exercises_desc
                )
            } else {
                BoxWithConstraints {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth()
                            .verticalScrollbar(listState, innerPadding),
                        state = listState,
                        contentPadding = readableContentPadding(maxWidth, innerPadding),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (state.permanentModificationProposals.isNotEmpty()) {
                            item(key = "permanent_modifications") {
                                LaunchedEffect(state.permanentModificationProposals) {
                                    if (state.permanentModificationProposals.isNotEmpty()) {
                                        listState.animateScrollToItem(0)
                                    }
                                }
                                PermanentModificationsCard(
                                    proposals = state.permanentModificationProposals,
                                    onApply = {
                                        viewModel.onEvent(
                                            ProgramExercisesEvent.ApplyPermanentModifications(it)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .animateItem()
                                )
                            }
                        }
                        itemsIndexed(
                            items = state.programExercises,
                            key = { _, it -> it.programExerciseId }
                        ) { index, programExercise ->
                            val exercise = remember(index) { state.exercises[index] }
                            val brightImage = remember { mutableStateOf(false) }

                            AnimatedVisibility(
                                !dragStarted.value,
                                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                ) {
                                    // add exercise here row
                                    TextButton(
                                        {
                                            navigator.navigate(
                                                ExercisesByMuscleDestination(
                                                    programName = programName,
                                                    programId = programId,
                                                    insertAtPosition = index,
                                                    returnAfterAdding = true
                                                )
                                            )
                                        }
                                    ) {
                                        Icon(
                                            painterResource(sharedR.drawable.ic_add),
                                            contentDescription = null,
                                        )
                                        Spacer(
                                            Modifier.width(ButtonDefaults.IconSpacing)
                                        )
                                        Text(stringResource(R.string.add_here))
                                    }
                                    if (index != 0) {
                                        SupersetSelection(
                                            linked = programExercise.supersetExercise ==
                                                    state.programExercises[index - 1].programExerciseId,
                                            onClick = {
                                                viewModel.onEvent(
                                                    ProgramExercisesEvent.UpdateSuperset(
                                                        index,
                                                        index - 1
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                            ProgramExerciseCard(
                                animatedVisibilityScope = animatedVisibilityScope,
                                navigator = navigator,
                                reorderableListState = reorderableLazyListState,
                                exercise = exercise,
                                programExercise = programExercise,
                                brightImage = brightImage,
                                dragStarted = dragStarted,
                                canMoveUp = index > 0,
                                canMoveDown = index + 1 < state.programExercises.size,
                                moveUp = {
                                    viewModel.onEvent(
                                        ProgramExercisesEvent.ReorderExercises(
                                            listOf(
                                                ProgramExerciseReorder(
                                                    programExercise.programExerciseId,
                                                    programExercise.orderInProgram - 1
                                                ),
                                                ProgramExerciseReorder(
                                                    state.programExercises[index - 1].programExerciseId,
                                                    programExercise.orderInProgram
                                                )
                                            )
                                        )
                                    )
                                },
                                moveDown = {
                                    viewModel.onEvent(
                                        ProgramExercisesEvent.ReorderExercises(
                                            listOf(
                                                ProgramExerciseReorder(
                                                    programExercise.programExerciseId,
                                                    programExercise.orderInProgram + 1
                                                ),
                                                ProgramExerciseReorder(
                                                    state.programExercises[index + 1].programExerciseId,
                                                    programExercise.orderInProgram
                                                )
                                            )
                                        )
                                    )
                                },
                                deleteExercise = {
                                    viewModel.onEvent(
                                        ProgramExercisesEvent.DeleteExercise(
                                            programExercise.programExerciseId
                                        )
                                    )
                                },
                                duplicateExercise = {
                                    viewModel.onEvent(
                                        ProgramExercisesEvent.DuplicateExercise(
                                            programExercise.programExerciseId
                                        )
                                    )
                                }
                            )
                        }
                        item{
                            var finalSpacerSize = 56.dp + 16.dp// large fab size + its padding FIXME: not hardcode
                            finalSpacerSize += 16.dp
                            Spacer(Modifier.height(finalSpacerSize))
                        }
                    }
                }
            }
        })
}

@Composable
fun SupersetSelection(
    linked: Boolean,
    onClick: () -> Unit,
) {
    Row(  // row with button for superset
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(CardDefaults.shape)
            .toggleable(value = linked, role = Role.Switch, onValueChange = { onClick() })
            .minimumInteractiveComponentSize()
            .padding(horizontal = 16.dp)
    ) {
        val orientation = remember { Animatable(0f) }
        val scale = remember { Animatable(1f) }
        LaunchedEffect(linked) {
            orientation.animateTo(if (linked) 90f else 0f)
        }
        LaunchedEffect(linked) {
            scale.animateTo(if (linked) 1.1f else 1f)
        }
        Icon(
            painterResource(if (linked)
                sharedR.drawable.ic_link
            else
                sharedR.drawable.ic_link_off),
            null, // the label and the state of the toggle say it
            Modifier
                .scale(scale.value)
                .rotate(orientation.value)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.superset),
            fontStyle = FontStyle.Italic,
            style = MaterialTheme.typography.bodySmall
        )
    }
}