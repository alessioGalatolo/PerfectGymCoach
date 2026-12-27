package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.SmartRestParams
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.GroupedCardScope
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.launch
import kotlin.time.Clock
import agdesigns.elevatefitness.shared.toLocalDateTime

private val RECORDINGS_DATE_FORMAT = LocalDateTime.Format {
    date(LocalDate.Formats.ISO_BASIC)
    char('_')
    hour(); minute()
}

private const val DEVELOPER_MODE_TAPS = 7
// taps after which the user is told how many are left
private const val DEVELOPER_MODE_TAPS_BEFORE_HINT = 3

@Composable
internal fun AboutPage(
    state: ProfileState,
    viewModel: ProfileViewModel,
    snackbarHostState: SnackbarHostState
) {
    val uriHandler = LocalUriHandler.current
    PageSection(title = stringResource(R.string.feedback_title)) {
        GroupedCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            subCard(onClick = {
                uriHandler.openUri("https://github.com/alessioGalatolo/PerfectGymCoach/issues")
            }) {
                ExternalLink(
                    title = stringResource(R.string.bug_report_title),
                    description = stringResource(R.string.bug_report_info),
                    leadingIcon = sharedR.drawable.ic_bug_report
                )
            }
            subCard(onClick = {
                uriHandler.openUri("https://github.com/alessioGalatolo/PerfectGymCoach/discussions")
            }) {
                ExternalLink(
                    title = stringResource(R.string.feature_requests_title),
                    description = stringResource(R.string.feature_request_info),
                    leadingIcon = sharedR.drawable.ic_feedback
                )
            }
            subCard(onClick = {
                uriHandler.openUri("https://github.com/alessioGalatolo/PerfectGymCoach")
            }) {
                ExternalLink(
                    title = stringResource(R.string.source_code_title),
                    description = stringResource(R.string.source_code_info),
                    leadingIcon = sharedR.drawable.ic_code
                )
            }
        }
    }
    if (state.developerMode) {
        PageSection(title = stringResource(R.string.developer_options_title)) {
            DeveloperOptionsContent(
                profileState = state,
                snackbarHost = snackbarHostState,
                viewModel = viewModel
            )
        }
    }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    // like Android's build number, tapping repeatedly unlocks developer mode
    var developerTaps by rememberSaveable { mutableIntStateOf(0) }
    fun showDeveloperMessage(message: String) {
        snackbarHostState.currentSnackbarData?.dismiss()
        scope.launch { snackbarHostState.showSnackbar(message) }
    }
    CardPageSection(title = stringResource(R.string.acknowledgements_title)) {
        Text(
            stringResource(R.string.acknowledgements),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clickable(
                    interactionSource = null,
                    indication = null
                ) {
                    if (state.developerMode) {
                        showDeveloperMessage(resources.getString(R.string.developer_mode_already_enabled))
                        return@clickable
                    }
                    developerTaps++
                    val remaining = DEVELOPER_MODE_TAPS - developerTaps
                    if (remaining <= 0) {
                        developerTaps = 0
                        viewModel.onEvent(ProfileEvent.ToggleDeveloperMode(true))
                        showDeveloperMessage(resources.getString(R.string.developer_mode_enabled))
                    } else if (developerTaps >= DEVELOPER_MODE_TAPS_BEFORE_HINT) {
                        showDeveloperMessage(
                            resources.getQuantityString(R.plurals.developer_mode_steps_away, remaining, remaining)
                        )
                    }
                }
        )
    }
}

@Composable
private fun DeveloperOptionsContent(
    profileState: ProfileState,
    snackbarHost: SnackbarHostState,
    viewModel: ProfileViewModel,
) {
    val noCompatibleWatchMessage = stringResource(R.string.requires_compatible_wearable)
    val scope = rememberCoroutineScope()
    val createDocForSensorRecordings = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(mimeType = "application/zip")
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ExportSensorRecordings(it)) }
    }
    var showDeleteSensorRecordingsDialog by rememberSaveable { mutableStateOf(false) }
    if (showDeleteSensorRecordingsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteSensorRecordingsDialog = false },
            title = { Text(stringResource(R.string.sensor_recordings_delete_title)) },
            text = {
                Text(pluralStringResource(
                    R.plurals.sensor_recordings_delete_text,
                    profileState.sensorRecordingsCount,
                    profileState.sensorRecordingsCount
                ))
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteSensorRecordingsDialog = false
                    viewModel.onEvent(ProfileEvent.DeleteSensorRecordings)
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSensorRecordingsDialog = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
    ) {
        subCard(onClick = {
            viewModel.onEvent(ProfileEvent.ToggleDeveloperMode(false))
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.developer_mode),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.developer_mode_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = true,
                    onCheckedChange = { viewModel.onEvent(ProfileEvent.ToggleDeveloperMode(it)) }
                )
            }
        }
        subCard(onClick = {
            viewModel.onEvent(ProfileEvent.ToggleSmartRest(!profileState.smartRest))
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.smart_rest_wear),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.smartRest,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleSmartRest(it))
                    }
                )
            }
        }
        if (profileState.smartRest) {
            smartRestParamsCards(
                params = profileState.smartRestParams,
                onParamsChange = { viewModel.onEvent(ProfileEvent.UpdateSmartRestParams(it)) }
            )
        }
        subCard(onClick = {
            if (profileState.wearSupportsTempoRom == true) {
                viewModel.onEvent(ProfileEvent.ToggleTempoRomTracking(
                    !profileState.tempoRomTracking
                ))
            } else {
                scope.launch {
                    snackbarHost.showSnackbar(noCompatibleWatchMessage)
                }
            }
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val tempoEnabled = profileState.wearSupportsTempoRom == true
                Text(
                    stringResource(R.string.tempo_rom_tracking_wear),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (tempoEnabled)
                        MaterialTheme.colorScheme.onSurfaceVariant
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.tempoRomTracking,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleTempoRomTracking(it))
                    },
                    enabled = tempoEnabled
                )
            }
        }
        subCard(onClick = {
            viewModel.onEvent(ProfileEvent.ToggleRecordSensorData(!profileState.recordSensorData))
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.record_sensor_data),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.record_sensor_data_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.recordSensorData,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleRecordSensorData(it))
                    }
                )
            }
        }
        subCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    pluralStringResource(
                        R.plurals.sensor_recordings_count,
                        profileState.sensorRecordingsCount,
                        profileState.sensorRecordingsCount
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (profileState.isSensorRecordingsExportLoading) {
                    CircularWavyProgressIndicator()
                } else {
                    val hasRecordings = profileState.sensorRecordingsCount > 0
                    TextButton(
                        onClick = {
                            val date = Clock.System.now().toLocalDateTime().format(RECORDINGS_DATE_FORMAT)
                            createDocForSensorRecordings.launch("sensor_recordings_$date.zip")
                        },
                        enabled = hasRecordings
                    ) {
                        Text(stringResource(R.string.backup_export))
                    }
                    TextButton(
                        onClick = { showDeleteSensorRecordingsDialog = true },
                        enabled = hasRecordings
                    ) {
                        Text(stringResource(R.string.delete))
                    }
                }
            }
        }
    }
}

// subCard contents are composable but the GroupedCard builder is not
private fun GroupedCardScope.smartRestParamsCards(
    params: SmartRestParams,
    onParamsChange: (SmartRestParams) -> Unit,
) {
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_recovery_fraction),
            value = params.recoveryFraction * 100f,
            unit = stringResource(R.string.unit_percent),
            onValueChange = { onParamsChange(params.copy(recoveryFraction = it / 100f)) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it > 0f && it <= 100f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_min_target_above_baseline),
            value = params.minTargetAboveBaseline.toFloat(),
            unit = stringResource(R.string.unit_bpm),
            onValueChange = { onParamsChange(params.copy(minTargetAboveBaseline = it.roundToInt())) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 0f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_baseline_percentile),
            value = params.baselinePercentile * 100f,
            unit = stringResource(R.string.unit_percent),
            onValueChange = { onParamsChange(params.copy(baselinePercentile = it / 100f)) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 0f && it < 100f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_peak_lookback),
            value = params.peakLookbackSecs.toFloat(),
            unit = stringResource(R.string.unit_seconds_short),
            onValueChange = { onParamsChange(params.copy(peakLookbackSecs = it.roundToLong())) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 0f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_smoothing_window),
            value = params.smoothingWindowSecs.toFloat(),
            unit = stringResource(R.string.unit_seconds_short),
            onValueChange = { onParamsChange(params.copy(smoothingWindowSecs = it.roundToLong())) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 1f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_settle),
            value = params.settleSecs.toFloat(),
            unit = stringResource(R.string.unit_seconds_short),
            onValueChange = { onParamsChange(params.copy(settleSecs = it.roundToLong())) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 0f },
        )
    }
    subCard {
        IncrementRow(
            label = stringResource(R.string.smart_rest_min_drop_from_peak),
            value = params.minDropFromPeak.toFloat(),
            unit = stringResource(R.string.unit_bpm),
            onValueChange = { onParamsChange(params.copy(minDropFromPeak = it.roundToInt())) },
            keyboardController = LocalSoftwareKeyboardController.current,
            focusManager = LocalFocusManager.current,
            isValueValid = { it >= 0f },
        )
    }
    if (params != SmartRestParams()) {
        subCard(onClick = { onParamsChange(SmartRestParams()) }) {
            Text(
                stringResource(R.string.smart_rest_reset_params),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ExternalLink(title: String, description: String, @DrawableRes leadingIcon: Int? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
    ) {
        if (leadingIcon != null) {
            Icon(
                painterResource(leadingIcon),
                null,
            )
            Spacer(Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.width(16.dp))
        Icon(
            painterResource(sharedR.drawable.ic_open_in_new),
            stringResource(R.string.open_in_icon_browser),
        )
    }
}
