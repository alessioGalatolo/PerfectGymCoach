package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.utils.displayRes
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Sex
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.shared.maybeLbToKg
import agdesigns.elevatefitness.ui.common.ConnectedToggleButtonGroup
import agdesigns.elevatefitness.ui.common.InfoDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.android.awaitFrame
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.yearsUntil

@Composable
internal fun PersonalDetailsPage(state: ProfileState, viewModel: ProfileViewModel) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var bmiDialogueShown by remember { mutableStateOf(false) }

    InfoDialog(dialogueIsOpen = bmiDialogueShown,
        toggleDialogue = { bmiDialogueShown = !bmiDialogueShown }
    ) {
        Text(stringResource(R.string.bmi_info))
    }
    CardPageSection(title = stringResource(R.string.personal_information_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            NameRow(
                name = state.name,
                onNameChange = { viewModel.onEvent(ProfileEvent.UpdateName(it)) }
            )
            PersonalInfoContent(
                userSex = state.sex,
                userBirthday = state.userBirthday,
                updateBirthday = { viewModel.onEvent(ProfileEvent.UpdateBirthday(it)) },
                onEditSex = { viewModel.onEvent(ProfileEvent.UpdateSex(it)) }
            )
        }
    }
    CardPageSection(title = stringResource(R.string.physical_measurements_title)) {
        PhysicalMeasurementsContent(
            profileState = state,
            viewModel = viewModel,
            keyboardController = keyboardController,
            focusManager = focusManager,
            onBmiInfoClick = { bmiDialogueShown = true }
        )
    }
}

@Composable
private fun NameRow(
    name: String,
    onNameChange: (String) -> Unit
) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    val textFieldState = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val submit = {
        keyboardController?.hide()
        isEditing = false
        onNameChange(textFieldState.text.toString())
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            // wait for the text field to be placed
            awaitFrame()
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (isEditing) {
            OutlinedTextField(
                state = textFieldState,
                isError = textFieldState.text.isBlank(),
                label = { Text(stringResource(R.string.name)) },
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    capitalization = KeyboardCapitalization.Words
                ),
                onKeyboardAction = KeyboardActionHandler { submit() },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )
            LabelTooltip(stringResource(R.string.done_icon)) {
                IconButton(onClick = submit) {
                    Icon(painterResource(sharedR.drawable.ic_check), stringResource(R.string.done_icon))
                }
            }
        } else {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = name.ifBlank { stringResource(R.string.what_is_your_name) },
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            LabelTooltip(stringResource(R.string.edit_icon_user_name)) {
                IconButton(onClick = {
                    textFieldState.setTextAndSelectAll(name)
                    isEditing = true
                }) {
                    Icon(painterResource(sharedR.drawable.ic_edit), stringResource(R.string.edit_icon_user_name))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PersonalInfoContent(
    userSex: Sex,
    userBirthday: Instant,
    updateBirthday: (Instant) -> Unit,
    onEditSex: (Sex) -> Unit,
) {
    var editYear by remember { mutableStateOf(false) }
    if (editYear) {
        val datePickerState = rememberDatePickerState(
            // the date picker works in UTC
            initialSelectedDateMillis = userBirthday.toLocalDate().atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        )
        val confirmEnabled = remember {
            derivedStateOf { datePickerState.selectedDateMillis != null }
        }
        DatePickerDialog(
            onDismissRequest = {
                editYear = false
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editYear = false
                        updateBirthday(Instant.fromEpochMilliseconds(datePickerState.selectedDateMillis!!))
                    },
                    enabled = confirmEnabled.value,
                ) {
                    Text(stringResource(R.string.dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { editYear = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        ) {
            // The verticalScroll will allow scrolling to show the entire month in case there is not
            // enough horizontal space (for example, when in landscape mode).
            // Note that it's still currently recommended to use a DisplayMode.Input at the state in
            // those cases.
            DatePicker(
                state = datePickerState,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Age Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val age = userBirthday.yearsUntil(Clock.System.now())

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.age),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = pluralStringResource(R.plurals.i_years, age, age),
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            LabelTooltip(stringResource(if (editYear) R.string.cancel_icon else R.string.edit_icon_age)) {
                IconButton(onClick = { editYear = true }) {
                    if (editYear) {
                        Icon(painterResource(sharedR.drawable.ic_close), stringResource(R.string.cancel_icon))
                    } else {
                        Icon(painterResource(sharedR.drawable.ic_edit), stringResource(R.string.edit_icon_age))
                    }
                }
            }
        }

        // Biological Sex Row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.sex),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )

            ConnectedToggleButtonGroup(
                options = Sex.entries,
                selected = userSex,
                onSelect = onEditSex,
                label = { stringResource(it.displayRes) },
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .weight(5f),
            )
        }
    }
}

@Composable
fun PhysicalMeasurementsContent(
    profileState: ProfileState,
    viewModel: ProfileViewModel,
    keyboardController: SoftwareKeyboardController?,
    focusManager: FocusManager,
    onBmiInfoClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Weight
        MeasurementRow(
            label = stringResource(R.string.weight),
            value = maybeKgToLb(profileState.weight, profileState.imperialSystem),
            unit = if (profileState.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
            onValueChange = { newWeight ->
                viewModel.onEvent(ProfileEvent.UpdateWeight(
                    maybeLbToKg(newWeight, profileState.imperialSystem)
                ))
            },
            keyboardController = keyboardController,
            focusManager = focusManager
        )

        // Height
        if (profileState.imperialSystem) {
            var isEditing by remember { mutableStateOf(false) }
            var feetText by remember { mutableStateOf((profileState.height / 2.54f / 12).toInt().toString()) }
            var inchesText by remember { mutableStateOf(((profileState.height / 2.54f) % 12).toInt().toString()) }
            val feetIsValid = feetText.toFloatOrNull() != null && feetText.toFloat() > 0
            val inchesIsValid = inchesText.toFloatOrNull() != null && inchesText.toFloat() in 0f..11f

            LaunchedEffect(profileState.height) {
                if (!isEditing) {
                    feetText = (profileState.height / 2.54f / 12).toInt().toString()
                    inchesText = ((profileState.height / 2.54f) % 12).toInt().toString()
                }
            }

            val submitValue = {
                if (feetIsValid && inchesIsValid) {
                    viewModel.onEvent(
                        ProfileEvent.UpdateHeight(
                            (feetText.toFloat() * 12 + inchesText.toFloat()) * 2.54f
                        )
                    )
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
                            text = stringResource(R.string.height),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.feet_inches_value, feetText, inchesText),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }

                    LabelTooltip(stringResource(R.string.edit_icon_measurement_i, stringResource(R.string.height))) {
                        IconButton(onClick = { isEditing = true }) {
                            Icon(painterResource(sharedR.drawable.ic_edit), stringResource(R.string.edit_icon_measurement_i, stringResource(R.string.height)))
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = feetText,
                        onValueChange = { feetText = it },
                        label = { Text(stringResource(R.string.height)) },
                        suffix = { Text(stringResource(R.string.unit_ft)) },
                        isError = !feetIsValid,
                        supportingText = {
                            if (!feetIsValid) {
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
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedTextField(
                        value = inchesText,
                        onValueChange = { inchesText = it },
                        label = { Text(stringResource(R.string.height)) },
                        suffix = { Text(stringResource(R.string.unit_in)) },
                        isError = !inchesIsValid,
                        supportingText = {
                            if (!inchesIsValid) {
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

                    LabelTooltip(stringResource(if (inchesIsValid && feetIsValid) R.string.done_icon else R.string.cancel_icon)) {
                        IconButton(
                            onClick = {
                                if (inchesIsValid && feetIsValid) {
                                    submitValue()
                                } else {
                                    feetText = (profileState.height / 2.54f / 12).toInt().toString()
                                    inchesText = ((profileState.height / 2.54f) % 12).toInt().toString()
                                    isEditing = false
                                }
                            }
                        ) {
                            if (inchesIsValid && feetIsValid) {
                                Icon(painterResource(sharedR.drawable.ic_check), stringResource(R.string.done_icon))
                            } else {
                                Icon(painterResource(sharedR.drawable.ic_close), stringResource(R.string.cancel_icon))
                            }
                        }
                    }
                }
            }
        } else {
            MeasurementRow(
                label = stringResource(R.string.height),
                value = profileState.height,
                unit = "cm",
                onValueChange = { newHeight ->
                    viewModel.onEvent(
                        ProfileEvent.UpdateHeight(
                            newHeight
                        )
                    )
                },
                keyboardController = keyboardController,
                focusManager = focusManager
            )
        }

        // BMI
        val bmi = profileState.bmi
        val bmiCategory = when {
            bmi < 18.5f -> stringResource(R.string.underweight)
            bmi > 30f -> stringResource(R.string.obese)
            bmi > 25f -> stringResource(R.string.overweight)
            else -> stringResource(R.string.normal)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.body_mass_index),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${(bmi * 10).roundToInt() / 10.0} ($bmiCategory)",
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            LabelTooltip(stringResource(R.string.info_icon_bmi)) {
                IconButton(onClick = onBmiInfoClick) {
                    Icon(painterResource(sharedR.drawable.ic_help), stringResource(R.string.info_icon_bmi))
                }
            }
        }
    }
}
