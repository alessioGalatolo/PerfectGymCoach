package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.SetType
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.screens.workout.ModificationSuggestion
import agdesigns.elevatefitness.ui.screens.workout.components.SuggestModificationCard
import agdesigns.elevatefitness.ui.screens.workout.components.WorkoutRepsWeightRow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrainingPage(state: ProfileState, viewModel: ProfileViewModel) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    PageSection(title = stringResource(R.string.suggestions_title)) {
        SuggestionsContent(state, viewModel)
    }
    PageSection(
        title = stringResource(R.string.equipment_increments_title),
        description = stringResource(R.string.default_increments_description)
    ) {
        GroupedCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            subCard {
                IncrementRow(
                    label = stringResource(R.string.barbell_increment),
                    value = state.incrementBarbell,
                    unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                    onValueChange = { viewModel.onEvent(ProfileEvent.UpdateIncrementBarbell(it)) },
                    keyboardController = keyboardController,
                    focusManager = focusManager
                )
            }
            subCard {
                IncrementRow(
                    label = stringResource(R.string.bodyweight_increment),
                    value = state.incrementBodyweight,
                    unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                    onValueChange = { viewModel.onEvent(ProfileEvent.UpdateIncrementBodyweight(it)) },
                    keyboardController = keyboardController,
                    focusManager = focusManager
                )
            }
            subCard {
                IncrementRow(
                    label = stringResource(R.string.cable_increment),
                    value = state.incrementCable,
                    unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                    onValueChange = { viewModel.onEvent(ProfileEvent.UpdateIncrementCable(it)) },
                    keyboardController = keyboardController,
                    focusManager = focusManager
                )
            }
            subCard {
                IncrementRow(
                    label = stringResource(R.string.dumbbell_increment),
                    value = state.incrementDumbbell,
                    unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                    onValueChange = { viewModel.onEvent(ProfileEvent.UpdateIncrementDumbbell(it)) },
                    keyboardController = keyboardController,
                    focusManager = focusManager
                )
            }
            subCard {
                IncrementRow(
                    label = stringResource(R.string.machine_increment),
                    value = state.incrementMachine,
                    unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                    onValueChange = { viewModel.onEvent(ProfileEvent.UpdateIncrementMachine(it)) },
                    keyboardController = keyboardController,
                    focusManager = focusManager
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionsContent(
    profileState: ProfileState,
    viewModel: ProfileViewModel,
) {
    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
    ) {
        subCard(
            onClick = {
                viewModel.onEvent(ProfileEvent.ToggleSuggestRepsWeight(
                    !profileState.suggestRepsWeight
                ))
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.suggest_reps_weight),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.suggestRepsWeight,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleSuggestRepsWeight(
                            !profileState.suggestRepsWeight
                        ))
                    }
                )
            }
            Spacer(Modifier.height(16.dp))
            WorkoutRepsWeightRow(
                "8",
                "25",
                0,
                0,
                totalWarmupSets = 0,
                projectedReps = if (profileState.suggestRepsWeight) "10" else null,
                projectedWeight = if (profileState.suggestRepsWeight) "30" else null,
                toBeDone = true,
                isDurationBased = false,
                imperialSystem = profileState.imperialSystem,
                setType = SetType.NORMAL,
                updateRowValues = { _, _ -> },
                deleteSet = {  },
                updateBottomBar = { _, _ -> },
                updateSetType = { _ -> },
            )
        }
        subCard(onClick = {
            viewModel.onEvent(ProfileEvent.ToggleSuggestWorkoutModifications(
                !profileState.suggestWorkoutModifications
            ))
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.suggest_workout_modifications),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.suggestWorkoutModifications,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleSuggestWorkoutModifications(it))
                    }
                )
            }
            AnimatedVisibility(
                profileState.suggestWorkoutModifications,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
            ) {
                Spacer(Modifier.height(16.dp))
                SuggestModificationCard(
                    isLoading = false,
                    hasDoneSomeSets = false,
                    modificationSuggestion = ModificationSuggestion(
                        type = WorkoutRecord.ModificationType.EXERCISE_SKIPPED,
                        originalModification = WorkoutRecord.WorkoutModification(
                            sourceProgramExerciseId = 0L,
                            sourceExerciseId = 0L,
                            sourceWorkoutExerciseId = 0L,
                            targetWorkoutExerciseId = 0L,
                            targetExerciseId = 0L,
                            modificationType = WorkoutRecord.ModificationType.EXERCISE_SKIPPED
                        )
                    ),
                    onAcceptSuggestion = { },
                    disableActions = true
                )
            }
        }
    }
}

@Composable
fun IncrementRow(
    label: String,
    value: Float,
    unit: String,
    onValueChange: (Float) -> Unit,
    keyboardController: SoftwareKeyboardController?,
    focusManager: FocusManager,
    isValueValid: (Float) -> Boolean = { it > 0f },
) {
    var isEditing by remember { mutableStateOf(false) }
    var textValue by remember { mutableStateOf(value.toString()) }
    val isValid by remember { derivedStateOf {
        textValue.toFloatOrNull()?.let(isValueValid) == true
    }}

    LaunchedEffect(value) {
        if (!isEditing) {
            textValue = value.toString()
        }
    }

    val submitValue = {
        if (isValid) {
            onValueChange(textValue.toFloat())
            isEditing = false
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!isEditing) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "$value $unit",
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            LabelTooltip(stringResource(R.string.edit_icon_increment_i, label)) {
                IconButton(onClick = { isEditing = true }) {
                    Icon(painterResource(sharedR.drawable.ic_edit), stringResource(R.string.edit_icon_increment_i, label))
                }
            }
        } else {
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                label = { Text(label) },
                suffix = { Text(unit) },
                isError = !isValid,
                supportingText = {
                    if (!isValid) {
                        Text(stringResource(R.string.please_enter_a_valid_number))
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitValue() }),
                modifier = Modifier.weight(1f)
            )

            LabelTooltip(stringResource(if (isValid) R.string.done_icon else R.string.cancel_icon)) {
                IconButton(
                    onClick = {
                        if (isValid) {
                            submitValue()
                        } else {
                            textValue = value.toString()
                            isEditing = false
                        }
                    }
                ) {
                    if (isValid) {
                        Icon(painterResource(sharedR.drawable.ic_check), stringResource(R.string.done_icon))
                    } else {
                        Icon(painterResource(sharedR.drawable.ic_close), stringResource(R.string.cancel_icon))
                    }
                }
            }
        }
    }
}
