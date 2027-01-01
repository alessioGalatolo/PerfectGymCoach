package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.utils.formatNumber
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.android.awaitFrame

/** Group of settings of a page, with an optional title and description */
@Composable
internal fun PageSection(
    title: String? = null,
    description: String? = null,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (title != null || description != null) {
            Spacer(Modifier.height(dimensionResource(R.dimen.header_to_content_padding)))
        }
        content()
    }
}

/** [PageSection] whose content goes in a single card */
@Composable
internal fun CardPageSection(
    title: String? = null,
    content: @Composable () -> Unit
) {
    PageSection(title) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                content()
            }
        }
    }
}

/** Also accepts a comma, the only separator on the number keyboard of some languages */
private fun String.toDecimalOrNull(): Float? = replace(',', '.').toFloatOrNull()

@Composable
fun MeasurementRow(
    label: String,
    value: Float,
    unit: String,
    onValueChange: (Float) -> Unit,
    keyboardController: SoftwareKeyboardController?,
    focusManager: FocusManager
) {
    var isEditing by remember { mutableStateOf(false) }
    var textValue by remember { mutableStateOf(TextFieldValue(value.toString())) }
    val isValid by remember { derivedStateOf {
        (textValue.text.toDecimalOrNull() ?: 0f) > 0
    }}

    LaunchedEffect(value) {
        if (!isEditing) {
            textValue = TextFieldValue(value.toString())
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isEditing) {
        if (isEditing) {
            // wait for the text field to be placed
            awaitFrame()
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val submitValue = {
        if (isValid) {
            textValue.text.toDecimalOrNull()?.let(onValueChange)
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
                    text = "${formatNumber(value)} $unit",
                    style = MaterialTheme.typography.bodyLarge
                )
            }

            LabelTooltip(stringResource(R.string.edit_icon_measurement_i, label)) {
                IconButton(onClick = {
                    // typing replaces the old value
                    textValue = value.toString().let { TextFieldValue(it, TextRange(0, it.length)) }
                    isEditing = true
                }) {
                    Icon(painterResource(sharedR.drawable.ic_edit), stringResource(R.string.edit_icon_measurement_i, label))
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
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitValue() }),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
            )

            LabelTooltip(stringResource(if (isValid) R.string.done_icon else R.string.cancel_icon)) {
                IconButton(
                    onClick = {
                        if (isValid) {
                            submitValue()
                        } else {
                            textValue = TextFieldValue(value.toString())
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
