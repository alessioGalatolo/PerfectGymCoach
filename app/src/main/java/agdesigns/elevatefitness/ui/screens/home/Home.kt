package agdesigns.elevatefitness.ui.screens.home

import agdesigns.elevatefitness.ui.common.verticalScrollbar
import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.ui.common.ContextMenu
import agdesigns.elevatefitness.ui.common.IconAndLabel
import agdesigns.elevatefitness.ui.common.contextMenu
import agdesigns.elevatefitness.ui.common.rememberContextMenuState
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.BuildConfig

import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import agdesigns.elevatefitness.ui.common.HealthConnectRequest
import agdesigns.elevatefitness.ui.common.rememberHealthConnectRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.ui.common.WorkoutCard
import agdesigns.elevatefitness.ui.navigation.AddProgramExerciseDestination
import agdesigns.elevatefitness.ui.navigation.AddProgramDestination
import agdesigns.elevatefitness.ui.navigation.AddWorkoutPlanDestination
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import agdesigns.elevatefitness.ui.navigation.CustomizePlanGenerationDestination
import agdesigns.elevatefitness.ui.navigation.PrimaryActionContent
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.HomeDestination
import agdesigns.elevatefitness.ui.navigation.WorkoutDestination
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.common.workoutKey
import agdesigns.elevatefitness.ui.common.SharedElementType
import agdesigns.elevatefitness.ui.common.lazyGroupedCard
import agdesigns.elevatefitness.ui.screens.plans.GeneratePlanButton
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.style.TextOverflow.Companion.Ellipsis
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlin.math.min
import agdesigns.elevatefitness.data.db.entity.WorkoutProgram
import agdesigns.elevatefitness.ui.common.isTwoColumn
import agdesigns.elevatefitness.utils.isMultiPaneLayout
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlin.time.Duration.Companion.milliseconds
import dev.zacsweers.metrox.viewmodel.metroViewModel

// how long each exercise image of the other programs is shown for
private const val IMAGE_FLIP_MILLIS = 2_000L

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class
)
fun SharedTransitionScope.Home(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    refreshContentRequest: SharedFlow<Any>,
    changePrimaryActionContent: (PrimaryActionContent) -> Unit,
    fabHeight: () -> Dp,
    viewModel: HomeViewModel = metroViewModel()
) {
    val state by viewModel.state.collectAsState()
    val requestHealthConnect = rememberHealthConnectRequester(state.healthConnect) {
        viewModel.onEvent(HomeEvent.HealthConnectWeightPermissionsResult)
    }
    val haptic = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()
    val multiPane = isMultiPaneLayout()
    // on multi-pane layouts also open the plan's programs, so they're listed next to the program
    val editProgram: (WorkoutProgram) -> Unit = { program ->
        if (multiPane) {
            state.currentPlan?.let { navigator.navigate(AddProgramDestination(planId = it)) }
        }
        navigator.navigate(
            AddProgramExerciseDestination(
                programName = program.name,
                programId = program.programId
            )
        )
    }
    // only used in the two-column layout
    val otherProgramsListState = rememberLazyListState()

    LaunchedEffect(refreshContentRequest) {
        refreshContentRequest.collect {
            if (it == HomeDestination) {
                // this refresh is for us
                lazyListState.animateScrollToItem(0)
                otherProgramsListState.animateScrollToItem(0)
            }
        }
    }

    // FABs are placed by parent, notify what to put
    LaunchedEffect(state.currentPlan) {
        changePrimaryActionContent (
            if (state.currentPlan == null)
                PrimaryActionContent(
                    icon = sharedR.drawable.ic_add,
                    labelId = R.string.home_fap_create_plan,
                    onClick = {
                        navigator.navigate(
                            AddWorkoutPlanDestination(openDialogNow = true)
                        )
                    }
                )
            else {
                PrimaryActionContent(
                    icon = sharedR.drawable.ic_content_paste,
                    labelId = R.string.change_workout_plan,
                    showLabel = true,
                    onClick = {
                        navigator.navigate(
                            AddWorkoutPlanDestination(openDialogNow = false)
                        )
                    }
                )
            }
        )
    }

    var resumeWorkoutPossible by remember {
        mutableStateOf(false)
    }

    val context = LocalContext.current
    // the workout can be running in another window: resuming or discarding it from here makes no sense
    val ongoingWorkoutTaskId by viewModel.ongoingWorkoutTaskId.collectAsState()
    val taskId = LocalActivity.current?.taskId
    val workoutInOtherWindow = ongoingWorkoutTaskId != null && ongoingWorkoutTaskId != taskId

    LaunchedEffect(state.currentWorkout){
        // done in order to avoid double dialog showing especially when slow transitioning into workout
        if (state.currentWorkout != null) delay(500)
        resumeWorkoutPossible = state.currentWorkout != null
    }
    // add dynamic launcher shortcuts based on current plan
    LaunchedEffect(state.currentProgram, state.programs) {
        val shortcuts = state.programs?.filterIndexed {
            index, program -> index != state.currentProgram
        }?.map {
            ShortcutInfoCompat.Builder(context, "start_workout_dyn_${it.programId}")
                .setShortLabel(getProgramDisplayName(it.name, context))
//                .setLongLabel(context.getString(R.string.shortcut_start_workout_long))
                .setIcon(IconCompat.createWithResource(context, sharedR.drawable.ic_exercise))
                .setIntent(Intent(Intent.ACTION_VIEW, "${BuildConfig.PHONE_SCHEME}://workout/${it.programId}".toUri()).apply {
                    setPackage(context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                })
                .build()
        }?.toMutableList() ?: mutableListOf()

        if (state.currentProgram != null) {
            val program = state.programs?.getOrNull(state.currentProgram!!)
            if (program != null) {
                shortcuts.add(0,
                    ShortcutInfoCompat.Builder(context, "start_workout_dyn_${program.programId}")
                        .setShortLabel(getProgramDisplayName(program.name, context))
                        .setIcon(IconCompat.createWithResource(context, sharedR.drawable.ic_event_upcoming))
                        .setIntent(
                            Intent(
                                Intent.ACTION_VIEW,
                                "${BuildConfig.PHONE_SCHEME}://workout/${program.programId}".toUri()
                            ).apply {
                                setPackage(context.packageName)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            })
                        .build()
                )
            }
        }
        // Replaces existing dynamic shortcuts
        if (shortcuts.isNotEmpty()) {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts.subList(
                0, min(
                    shortcuts.size,
                    ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
                )
            ))
        }
    }
    Scaffold(
        // use a primary container to put emphasis on upcoming workout in elevated card
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { innerPadding ->
        if (state.currentPlan == null) {
            EmptyScreenInfo(
                icon = sharedR.drawable.ic_home,
                titleRes = R.string.empty_home,
                subtitleRes = R.string.empty_home_subtitle
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                GeneratePlanButton(navigator)
            }
        } else if (state.programs?.isEmpty() == true) {
            EmptyScreenInfo(
                icon = sharedR.drawable.ic_description,
                titleRes = R.string.empty_no_programs,
                subtitleRes = R.string.empty_home_program
            ) {
                Button(onClick = {
                    navigator.navigate(
                        AddProgramDestination(
                            planId = state.currentPlan!!,
                            openDialogNow = true
                        )
                    )
                }, modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 16.dp)
                ) {
                    Text(stringResource(id = R.string.add_program))
                }
                TextButton(
                    onClick = {
                        navigator.navigate(
                            AddWorkoutPlanDestination()
                        )
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text(stringResource(R.string.change_workout_plan)) }
                Spacer(modifier = Modifier.height(8.dp))
            }
        } else if (state.programs?.isNotEmpty() == true
            && state.currentProgram != null
        ) {
            var currentProgram = state.programs?.getOrNull(state.currentProgram!!)
            // the check below should not be necessary anymore, the bug was fixed elsewhere
            if (currentProgram == null) {
                currentProgram = state.programs?.get(0)!!
            }
            val currentExercises =
                state.exercisesAndInfo[currentProgram.programId]?.sortedBy {
                    it.orderInProgram
                } ?: emptyList()
            // now that we got current program, roll homeState.programs so that currentProgram.orderInWorkoutPlan+1 is first
            val otherPrograms = remember(state.programs, currentProgram) {
                state.programs!!.minus(currentProgram).sortedBy {
                    (it.orderInWorkoutPlan - currentProgram.orderInWorkoutPlan).mod(state.programs!!.size)
                }
            }
            val otherProgramsCardColors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
            // Remembered here because the grouped card builder below is not composable. The
            // pager is hoisted too, so that a click on the card can open the workout on the
            // exercise currently shown (the shared image and title follow the pager).
            val otherProgramsSharedContentState = otherPrograms.map { program ->
                key(program.programId) {
                    rememberSharedContentState(
                        workoutKey(SharedElementType.Bounds, program.programId)
                    )
                }
            }
            val emptyWorkoutSharedContentState = rememberSharedContentState(
                workoutKey(SharedElementType.Bounds, programId = null)
            )
            val contextMenuStates = otherPrograms.map { key(it.programId) { rememberContextMenuState() } }
            val otherProgramsPagerStates = otherPrograms.map { program ->
                key(program.programId) {
                    rememberPagerState(pageCount = {
                        state.exercisesAndInfo[program.programId]?.size ?: 0
                    })
                }
            }
            // Resume, reminder and the upcoming workout
            val mainItems: LazyListScope.() -> Unit = {
                // Resume workout if available
                item {
                    AnimatedVisibility(
                        // this screen may come back after the workout ended elsewhere (e.g., opened
                        // from the watch in another activity): hide it right away then
                        resumeWorkoutPossible && state.currentWorkout != null && !workoutInOtherWindow,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
                    ) {
                        ResumeWorkoutCard(
                            resumeExercises = state.resumedWorkoutExercises,
                            modifier = Modifier
                                .padding(horizontal = dimensionResource(R.dimen.screen_edge_padding))
                                .padding(top = 16.dp)
                                .sharedBounds(
                                    sharedContentState = rememberSharedContentState(
                                        workoutKey(SharedElementType.Bounds, 0L, resumeWorkout = true)
                                    ),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    }
                                ),
                            onClose = {
                                // still clickable while it is animating out
                                if (!workoutInOtherWindow) {
                                    viewModel.onEvent(HomeEvent.ResetCurrentWorkout)
                                    resumeWorkoutPossible = false
                                }
                            },
                            onResume = {
                                // still clickable while it is animating out
                                if (state.currentWorkout != null) navigator.navigate(
                                    WorkoutDestination(
                                        programId = 0L,
                                        resumeWorkout = true
                                    )
                                )
                            }
                        )
                    }
                }
                // Plan change reminder
                item {
                    AnimatedVisibility(
                        visible = state.showPlanChangeReminder,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + scaleOut(MaterialTheme.motionScheme.defaultSpatialSpec())
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        PlanChangeReminder(
                            cycleCount = state.planCycleCount,
                            navigator = navigator,
                            onDismiss = { viewModel.onEvent(HomeEvent.DismissPlanChangeReminder) },
                            modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.screen_edge_padding))
                        )
                    }
                }
                // Health Connect weight sync, for who connected before it was available
                item {
                    AnimatedVisibility(
                        visible = state.offerHealthConnectWeightSync,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + scaleOut(MaterialTheme.motionScheme.defaultSpatialSpec())
                    ) {
                        HealthConnectWeightSyncOffer(
                            onEnable = { requestHealthConnect(HealthConnectRequest.WEIGHT) },
                            onDismiss = { viewModel.onEvent(HomeEvent.DismissHealthConnectWeightSyncOffer) },
                            modifier = Modifier
                                .padding(horizontal = dimensionResource(R.dimen.screen_edge_padding))
                                .padding(top = 16.dp)
                        )
                    }
                }
                item {
                    // Coming next
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(id = R.string.coming_next),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.header_to_content_padding)))
                    val contextMenuState = rememberContextMenuState()
                    Box(Modifier.contextMenu(contextMenuState)) {
                        ContextMenu(
                            contextMenuState,
                            programMenuItems(
                                quickStart = {
                                    navigator.navigate(
                                        WorkoutDestination(
                                            programId = currentProgram.programId,
                                            previewExercise = currentExercises.first(),
                                            quickStart = true
                                        )
                                    )
                                }.takeIf { currentExercises.isNotEmpty() },
                                edit = { editProgram(currentProgram) }
                            )
                        )
                        WorkoutCard(
                            program = currentProgram,
                            exercises = currentExercises,
                            cardShape = MaterialTheme.shapes.extraLarge,
                            cardElevation = 2.dp,
                            // TODO: add message when no exercises in the program
                            onCardClick = { previewExercise ->
                                navigator.navigate(
                                    WorkoutDestination(
                                        programId = currentProgram.programId,
                                        previewExercise = previewExercise
                                    ),
                                )
                            },
                            navigator = navigator,
                            // FIXME: suboptimal solution
                            cardModifier = Modifier
                                .padding(horizontal = dimensionResource(R.dimen.screen_edge_padding))
                                .sharedBounds(
                                    sharedContentState = rememberSharedContentState(
                                        workoutKey(SharedElementType.Bounds, currentProgram.programId)
                                    ),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    }
    //                            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds
                                ),
                            imageModifier = Modifier
                                .sharedBounds(
                                    sharedContentState =
                                        rememberSharedContentState(
                                            workoutKey(SharedElementType.Image, currentProgram.programId)
                                        ),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.extraLarge),
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    }
                                )
                                .graphicsLayer(
                                    shape = MaterialTheme.shapes.extraLarge,
                                    clip = true
                                ),
                            // bounds, not element: the Workout title is a different text and style
                            exerciseModifier = Modifier
                                .sharedBounds(
                                    sharedContentState = rememberSharedContentState(
                                        workoutKey(SharedElementType.Title, currentProgram.programId)
                                    ),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    },
                                    resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                    zIndexInOverlay = 1f
                                ),
                            trailingIcons = {
                                LabelTooltip(stringResource(R.string.edit_icon_program)) {
                                    IconButton(onClick = {
                                        editProgram(currentProgram)
                                    }) {
                                        Icon(
                                            painterResource(sharedR.drawable.ic_edit),
                                            stringResource(R.string.edit_icon_program)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
            val otherProgramsItems: LazyListScope.() -> Unit = {
                if (otherPrograms.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(id = R.string.other_programs),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.screen_edge_padding))
                        )
                        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.header_to_content_padding)))
                    }
                    lazyGroupedCard(
                        colors = otherProgramsCardColors,
                        innerCardPadding = 0.dp
                    ) {
                        otherPrograms.forEachIndexed { programIndex, program ->
                            val sharedState = otherProgramsSharedContentState[programIndex]
                            val pagerState = otherProgramsPagerStates[programIndex]
                            val exs = state.exercisesAndInfo[program.programId]?.sortedBy {
                                it.orderInProgram
                            } ?: emptyList()
                            val quickStart = {
                                navigator.navigate(
                                    WorkoutDestination(
                                        programId = program.programId,
                                        previewExercise = exs[pagerState.currentPage],
                                        quickStart = true
                                    )
                                )
                            }
                            subCard(
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .sharedBounds(
                                        sharedContentState = sharedState,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = { _, _ ->
                                            MotionScheme.expressive().slowSpatialSpec()
                                        }
                                    )
                                    .fillMaxWidth()
                                    .contextMenu(contextMenuStates[programIndex])
                                    .combinedClickable(
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            editProgram(program)
                                        }
                                    ) {
                                        navigator.navigate(
                                            WorkoutDestination(
                                                programId = program.programId,
                                                previewExercise = exs.getOrNull(pagerState.currentPage)
                                            )
                                        )
                                    }
                            ) {
                                ContextMenu(
                                    contextMenuStates[programIndex],
                                    programMenuItems(
                                        quickStart = quickStart.takeIf { exs.isNotEmpty() },
                                        edit = { editProgram(program) }
                                    )
                                )
                                Column {
                                    // Main content row
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp) // Slightly reduced padding
                                    ) {
                                        // Exercise image pager
                                        if (exs.isNotEmpty()) {
                                            // the list may keep rows composed while they are off screen
                                            var imageVisible by remember { mutableStateOf(false) }
                                            HorizontalPager(
                                                state = pagerState,
                                                userScrollEnabled = false,
                                                modifier = Modifier
                                                    .onVisibilityChanged { imageVisible = it }
                                                    .sharedBounds(
                                                        sharedContentState = rememberSharedContentState(
                                                            workoutKey(SharedElementType.Image, program.programId)
                                                        ),
                                                        animatedVisibilityScope = animatedVisibilityScope,
                                                        clipInOverlayDuringTransition = OverlayClip(
                                                            MaterialTheme.shapes.small
                                                        ),
                                                        boundsTransform = { _, _ ->
                                                            MotionScheme.expressive().slowSpatialSpec()
                                                        }
                                                    )
                                                    .size(80.dp) // Smaller image for less emphasis
                                                    .clip(MaterialTheme.shapes.small)
                                            ) { page ->
                                                AsyncImage(
                                                    model = exs[page].image,
                                                    contentDescription = stringResource(id = R.string.exercise_image),
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                    colorFilter = ColorFilter.tint(
                                                        Color.Black.copy(alpha = 0.1f),
                                                        BlendMode.Darken
                                                    ) // Subtle overlay for less prominence
                                                )
                                            }

                                            LaunchedEffect(pagerState, exs.size, imageVisible) {
                                                while (imageVisible) {
                                                    // aligned to the clock, so that all the rows flip together
                                                    delay((IMAGE_FLIP_MILLIS - SystemClock.uptimeMillis() % IMAGE_FLIP_MILLIS).milliseconds)
                                                    if (!animatedVisibilityScope.transition.isRunning) {
                                                        pagerState.animateScrollToPage(
                                                            (pagerState.currentPage + 1) % exs.size
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        // Program info column
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        ) {
                                            Text(
                                                text = getProgramDisplayName(program.name),
                                                style = MaterialTheme.typography.titleMedium, // Smaller title
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(4.dp))

                                            // Exercise preview - show max 3 for cleaner look
                                            exs.take(3).forEachIndexed { exerciseIndex, exercise ->
                                                var exerciseName = exercise.name
                                                if (exercise.variation.isNotBlank()) {
                                                    exerciseName += " (${exercise.variation})"
                                                }
                                                exerciseName += ": "

                                                var exInfo = "${exercise.reps.size}x${exercise.reps.min()}"
                                                if (exercise.reps.distinct().size > 1) {
                                                    exInfo += "+"
                                                }
                                                exInfo += " • ${exercise.rest.min()}s"
                                                if (exercise.rest.distinct().size > 1) {
                                                    exInfo += "+"
                                                }

                                                val modifier = if (exerciseIndex == pagerState.currentPage) {
                                                    Modifier.sharedBounds(
                                                        sharedContentState = rememberSharedContentState(
                                                            workoutKey(SharedElementType.Title, program.programId)
                                                        ),
                                                        animatedVisibilityScope = animatedVisibilityScope,
                                                        boundsTransform = { _, _ ->
                                                            MotionScheme.expressive().slowSpatialSpec()
                                                        },
                                                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                                        zIndexInOverlay = 1f
                                                    )
                                                } else Modifier

                                                Text(
                                                    text = exerciseName + exInfo,
                                                    modifier = modifier,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                                    maxLines = 1,
                                                    overflow = Ellipsis
                                                )
                                            }

                                            if (exs.size > 3) {
                                                Text(
                                                    text = stringResource(
                                                        R.string.i_more_exercises,
                                                        exs.size - 2
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = Ellipsis
                                                )
                                            }
                                        }

                                        // Action buttons - more compact
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            LabelTooltip(stringResource(R.string.edit_program_icon)) {
                                                IconButton(
                                                    onClick = {
                                                        editProgram(program)
                                                    }
                                                ) {
                                                    Icon(
                                                        painterResource(sharedR.drawable.ic_edit),
                                                        contentDescription = stringResource(R.string.edit_program_icon),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            if (exs.isNotEmpty()) {
                                                LabelTooltip(stringResource(R.string.quick_start_icon)) {
                                                    IconButton(
                                                        onClick = quickStart
                                                    ) {
                                                        Icon(
                                                            painterResource(sharedR.drawable.ic_rocket_launch),
                                                            contentDescription = stringResource(R.string.quick_start_icon),
                                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        // Empty program in case user wants to have a one use program for a single workout
                        subCard(
                            onClick = {
                                navigator.navigate(
                                    WorkoutDestination(
                                        programId = null,
                                    )
                                )
                            },
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .sharedBounds(
                                    sharedContentState = emptyWorkoutSharedContentState,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        MotionScheme.expressive().slowSpatialSpec()
                                    }
                                )
                                .fillMaxWidth()
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Start,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp) // Slightly reduced padding
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(80.dp)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                ) {
                                    Icon(
                                        painterResource(sharedR.drawable.ic_add),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))

                                Column(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                ) {
                                    Text(
                                        text = stringResource(R.string.start_empty_workout),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = stringResource(R.string.empty_workout_description),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    )
                                }
                            }

                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (isTwoColumn) {
                    // Wide layout: upcoming workout on the left, other programs on the right
                    val layoutDirection = LocalLayoutDirection.current
                    Row(Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = lazyListState,
                            contentPadding = PaddingValues(
                                start = innerPadding.calculateStartPadding(layoutDirection),
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding() + 16.dp
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight()
                                .verticalScrollbar(lazyListState, innerPadding)
                        ) {
                            mainItems()
                        }
                        LazyColumn(
                            state = otherProgramsListState,
                            contentPadding = PaddingValues(
                                end = innerPadding.calculateEndPadding(layoutDirection),
                                top = innerPadding.calculateTopPadding() + 16.dp,
                                bottom = innerPadding.calculateBottomPadding()
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScrollbar(otherProgramsListState, innerPadding)
                        ) {
                            otherProgramsItems()
                            item {
                                Spacer(modifier = Modifier.height(fabHeight() + 16.dp))
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = innerPadding,
                        modifier = Modifier.verticalScrollbar(lazyListState, innerPadding)
                    ) {
                        mainItems()
                        item {
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.section_spacing)))
                        }
                        otherProgramsItems()
                        item {
                            Spacer(modifier = Modifier.height(fabHeight() + 16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HealthConnectWeightSyncOffer(
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    painter = painterResource(sharedR.drawable.ic_monitor_weight),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(24.dp)
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.health_connect_weight_offer_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(R.string.health_connect_weight_offer_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Text(stringResource(R.string.health_connect_weight_offer_dismiss))
                }
                Button(onClick = onEnable) {
                    Text(stringResource(R.string.health_connect_weight_sync))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanChangeReminder(
    cycleCount: Int,
    navigator: DestinationsNavigator,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    painter = painterResource(sharedR.drawable.ic_info),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(24.dp)
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.time_to_change_plan),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = if (cycleCount >= 8) {
                            stringResource(R.string.plan_change_reason_cycles, cycleCount)
                        } else {
                            stringResource(R.string.plan_change_reason_diminishing)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                LabelTooltip(stringResource(R.string.close_icon)) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            painter = painterResource(sharedR.drawable.ic_close),
                            contentDescription = stringResource(R.string.close_icon),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        navigator.navigate(
                            AddWorkoutPlanDestination(openDialogNow = true)
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onTertiaryContainer)
                ) {
                    Icon(painterResource(sharedR.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.create_plan))
                }

                Button(
                    onClick = {
                        navigator.navigate(
                            CustomizePlanGenerationDestination
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(painterResource(sharedR.drawable.ic_auto_awesome), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.generate_plan))
                }
            }
        }
    }
}

/** Actions of a program in the menu opened by a right click, no [quickStart] if it is empty. */
@Composable
private fun programMenuItems(quickStart: (() -> Unit)?, edit: () -> Unit): List<IconAndLabel> = listOfNotNull(
    quickStart?.let {
        IconAndLabel(sharedR.drawable.ic_rocket_launch, stringResource(R.string.quick_start), onClick = it)
    },
    IconAndLabel(sharedR.drawable.ic_edit, stringResource(R.string.edit_icon_program), onClick = edit),
)

@Composable
fun ResumeWorkoutCard(
    resumeExercises: List<ExerciseRecordAndInfo>,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onResume: () -> Unit,
) {
    Card(
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.resume_unfinished_workout),
                modifier = Modifier
                    .padding(16.dp)
                    .weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            LabelTooltip(stringResource(R.string.close_icon)) {
                IconButton(
                    onClose,
                    modifier = Modifier.padding(8.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Icon(
                        painterResource(sharedR.drawable.ic_close),
                        contentDescription = stringResource(R.string.close_icon)
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.resume_workout_info),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (resumeExercises.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Text(stringResource(R.string.exercises_completed), style = MaterialTheme.typography.titleMedium, modifier = Modifier
                .padding(top = 8.dp)
                .padding(horizontal = 16.dp))
        }
        for (ex in resumeExercises) {
            Text(
                fontStyle = FontStyle.Italic,
                text = "${ex.name} • ${ex.reps.size} ${stringResource(R.string.sets)}",
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(start = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onClose) {
                Text(text = stringResource(R.string.discard_workout))
            }
            Button(onClick = onResume) {
                Text(text = stringResource(R.string.resume))
            }
        }
    }
}