package agdesigns.elevatefitness.ui.screens.view_exercises

import agdesigns.elevatefitness.utils.muscleNameResource
import agdesigns.elevatefitness.utils.imageRes
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Exercise
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.ui.navigation.AddExerciseDialogDestination
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ViewExercisesDestination
import agdesigns.elevatefitness.ui.common.SharedElementGeneralKeys
import agdesigns.elevatefitness.ui.common.lazyGroupedCard
import agdesigns.elevatefitness.utils.plus
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.res.stringResource
import agdesigns.elevatefitness.ui.common.readableContentPadding
import androidx.compose.foundation.layout.BoxWithConstraints

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun SharedTransitionScope.ExercisesByMuscle(
    animatedVisibilityScope: AnimatedVisibilityScope,
    navigator: DestinationsNavigator,
    programName: String,
    programId: Long = 0L,
    workoutId: Long = 0L,
    returnAfterAdding: Boolean = false, // if adding a single exercise to workout, return to workout instead of program
    insertAtPosition: Int? = null,
) {
    // scroll behaviour for top bar
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState()
    )

    val muscleCardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface
    )
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarText = stringResource(R.string.snackbar_exercise_added)
    LaunchedEffect(Unit) {
        val maybeSuccessfulAdd = navigator.consumeResult(
            AddExerciseDialogDestination.ADDITION_OUTCOME_KEY
        )
        if (maybeSuccessfulAdd == true) {
            snackbarHostState.showSnackbar(snackbarText)
        }
    }


    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .sharedBounds(
                rememberSharedContentState(
                    SharedElementGeneralKeys.FAB_TO_VIEW
                ),
                animatedVisibilityScope,
                // same spring as the FAB side in AddProgramExercise
                boundsTransform = BoundsTransform { _, _ ->
                    MotionScheme.expressive().slowSpatialSpec()
                }
            ),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            LargeFlexibleTopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                title = { Text(stringResource(R.string.add_exercise)) },
                // the program name can be long (e.g. generated ones list all their muscles)
                subtitle = {
                    Text(
                        getProgramDisplayName(programName),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(
                        onClick = { navigator.navigateUp() },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    ) {
                        Icon(
                            painter = painterResource(sharedR.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.go_back_icon)
                        )
                    }
                }
            )
        }, content = { innerPadding ->
            BoxWithConstraints {
                LazyColumn(
                    contentPadding = readableContentPadding(maxWidth, innerPadding + PaddingValues(
                        bottom = dimensionResource(R.dimen.screen_edge_padding)
                    )),
                ) {
                    item {
                        // search bar
                        val searchBarState = rememberSearchBarState()
                        val textFieldState = rememberTextFieldState()
                        LaunchedEffect(searchBarState.currentValue) {
                            if (searchBarState.currentValue == SearchBarValue.Expanded) {
                                searchBarState.snapTo(0f)
                                navigator.navigate(
                                    ViewExercisesDestination(
                                        programId = programId,
                                        workoutId = workoutId,
                                        insertAtPosition = insertAtPosition,
                                        muscleOrdinal = Exercise.Muscle.EVERYTHING.ordinal,
                                        focusSearch = true,
                                        programName = programName,
                                        returnAfterAdding = returnAfterAdding,
                                    )
                                )
                            }
                        }
                        SearchBarDefaults.InputField(
                            colors = SearchBarDefaults.inputFieldColors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedContainerColor = MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.padding(dimensionResource(R.dimen.screen_edge_padding)),
                            searchBarState = searchBarState,
                            textFieldState = textFieldState,
                            readOnly = true,
                            onSearch = { navigator.navigate(
                                ViewExercisesDestination(
                                    programId = programId,
                                    workoutId = workoutId,
                                    insertAtPosition = insertAtPosition,
                                    muscleOrdinal = Exercise.Muscle.EVERYTHING.ordinal,
                                    focusSearch = true,
                                    programName = programName,
                                    returnAfterAdding = returnAfterAdding,
                                )
                            ) },
                            placeholder = { Text(stringResource(R.string.search_exercise)) },
                            leadingIcon = {
                                Icon(painterResource(sharedR.drawable.ic_search), contentDescription = null)
                            }
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    lazyGroupedCard(
                        colors = muscleCardColors,
                        innerCardPadding = 0.dp,
                    ) {
                        Exercise.Muscle.entries.forEach { muscle ->
                            subCard(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                onClick = {
                                    navigator.navigate(
                                        ViewExercisesDestination(
                                            programId = programId,
                                            workoutId = workoutId,
                                            insertAtPosition = insertAtPosition,
                                            muscleOrdinal = muscle.ordinal,
                                            programName = programName,
                                            returnAfterAdding = returnAfterAdding,
                                        )
                                    )
                                }
                            ) {
                                Row (Modifier.padding(dimensionResource(R.dimen.card_inner_padding))){
                                    Surface(
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.surfaceBright
                                    ) {
                                        Image(
                                            painter = painterResource(muscle.imageRes),
                                            contentDescription = stringResource(R.string.image_highlighting_the_muscle),
                                            modifier = Modifier
                                                // Set image size to 40 dp
                                                .size(80.dp)
                                                // Clip image to be shaped as a circle
                                                .clip(CircleShape)
                                                .padding(4.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.align(Alignment.CenterVertically).padding(8.dp)) {
                                        Text(text = stringResource(muscle.muscleNameResource), fontWeight = FontWeight.Bold)
    //                                Spacer(modifier = Modifier.height(4.dp))
    //                                Text(text = "Some exercise names...") // TODO
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}