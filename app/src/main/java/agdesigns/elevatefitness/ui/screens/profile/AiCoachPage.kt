package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.OnDeviceAiStatus
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.OnDeviceAiLanguageCard
import agdesigns.elevatefitness.ui.common.OnDeviceAiPersonalitySlider
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AiCoachPage(
    profileState: ProfileState,
    viewModel: ProfileViewModel,
) {
    var onDeviceAiDownloadDialogShown by rememberSaveable { mutableStateOf(false) }
    var onDeviceAiLanguageWarningShown by rememberSaveable { mutableStateOf(false) }
    val turnOnOnDeviceAi = {
        if (profileState.onDeviceAiStatus == OnDeviceAiStatus.DOWNLOADABLE) {
            // the model download is big, make sure the user knows before starting it
            onDeviceAiDownloadDialogShown = true
        } else {
            viewModel.onEvent(ProfileEvent.ToggleOnDeviceAi(true))
        }
    }
    if (onDeviceAiDownloadDialogShown) {
        AlertDialog(
            onDismissRequest = { onDeviceAiDownloadDialogShown = false },
            icon = { Icon(painterResource(sharedR.drawable.ic_download), contentDescription = null) },
            title = { Text(stringResource(R.string.on_device_ai_download_title)) },
            text = { Text(stringResource(R.string.on_device_ai_download_info)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeviceAiDownloadDialogShown = false
                    viewModel.onEvent(ProfileEvent.ToggleOnDeviceAi(true))
                }) {
                    Text(stringResource(R.string.on_device_ai_download_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDeviceAiDownloadDialogShown = false }) {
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
        // a device without (a supported) Gemini Nano can only turn it off (e.g. restored preferences)
        val onDeviceAiToggleEnabled = profileState.onDeviceAi || profileState.onDeviceAiStatus !in
            setOf(OnDeviceAiStatus.UNAVAILABLE, OnDeviceAiStatus.UNSUPPORTED_VERSION)
        val toggleOnDeviceAi = { newValue: Boolean ->
            when {
                !newValue -> viewModel.onEvent(ProfileEvent.ToggleOnDeviceAi(false))
                // turned on from the warning, trying again closes it
                profileState.onDeviceAiNotInEnglish ->
                    onDeviceAiLanguageWarningShown = !onDeviceAiLanguageWarningShown
                else -> turnOnOnDeviceAi()
            }
        }
        subCard(onClick = {
            if (onDeviceAiToggleEnabled) toggleOnDeviceAi(!profileState.onDeviceAi)
        }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.on_device_ai),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val context = LocalContext.current
                    val downloadedBytes = profileState.onDeviceAiDownloadedBytes
                    Text(
                        when (profileState.onDeviceAiStatus) {
                            OnDeviceAiStatus.UNAVAILABLE -> stringResource(R.string.on_device_ai_unavailable)
                            OnDeviceAiStatus.UNSUPPORTED_VERSION -> stringResource(
                                R.string.on_device_ai_unsupported_version,
                                profileState.onDeviceAiModelName.orEmpty()
                            )
                            OnDeviceAiStatus.DOWNLOADING -> if (downloadedBytes != null && downloadedBytes > 0) {
                                stringResource(
                                    R.string.on_device_ai_downloading_progress,
                                    Formatter.formatShortFileSize(context, downloadedBytes)
                                )
                            } else stringResource(R.string.on_device_ai_downloading)
                            OnDeviceAiStatus.DOWNLOADABLE -> if (profileState.onDeviceAi) {
                                stringResource(R.string.on_device_ai_needs_download)
                            } else stringResource(R.string.on_device_ai_info_download)
                            OnDeviceAiStatus.AVAILABLE, OnDeviceAiStatus.UNKNOWN ->
                                stringResource(R.string.on_device_ai_info)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.onDeviceAi,
                    enabled = onDeviceAiToggleEnabled,
                    onCheckedChange = { toggleOnDeviceAi(it) }
                )
            }
            OnDeviceAiLanguageCard(
                visible = onDeviceAiLanguageWarningShown && profileState.onDeviceAiNotInEnglish && !profileState.onDeviceAi,
                onConfirm = {
                    onDeviceAiLanguageWarningShown = false
                    turnOnOnDeviceAi()
                },
                modifier = Modifier.padding(top = 12.dp)
            )
            AnimatedVisibility(
                profileState.onDeviceAi,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
            ) {
                OnDeviceAiPersonalitySlider(
                    personality = profileState.onDeviceAiPersonality,
                    onPersonalityChange = { viewModel.onEvent(ProfileEvent.SetOnDeviceAiPersonality(it)) },
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
    }
}
