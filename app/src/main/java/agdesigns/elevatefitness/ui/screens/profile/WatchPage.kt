package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.ui.common.LabelTooltip
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.InfoDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WatchPage(
    profileState: ProfileState,
    viewModel: ProfileViewModel,
) {
    var helpDialogShown by remember { mutableStateOf(false) }

    InfoDialog(
        dialogueIsOpen = helpDialogShown,
        toggleDialogue = { helpDialogShown = !helpDialogShown }
    ) {
        Text(stringResource(R.string.wearable_help_info))
    }

    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
    ) {
        if (!profileState.hasConnectedWatch) {
            subCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painterResource(sharedR.drawable.ic_watch),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.no_wearable_connected),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            stringResource(R.string.no_wearable_connected_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LabelTooltip(stringResource(R.string.info_icon_wearable)) {
                        IconButton(onClick = { helpDialogShown = true }) {
                            Icon(
                                painterResource(sharedR.drawable.ic_help),
                                stringResource(R.string.info_icon_wearable)
                            )
                        }
                    }
                }
            }
        } else {
            subCard(
                onClick = {
                    viewModel.onEvent(ProfileEvent.ToggleAutoOpenWear(!profileState.autoOpenWear))
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.auto_open_wearos),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = profileState.autoOpenWear,
                        onCheckedChange = { viewModel.onEvent(ProfileEvent.ToggleAutoOpenWear(it)) }
                    )
                }
            }
            subCard(
                onClick = {
                    viewModel.onEvent(ProfileEvent.ToggleWearKeepScreenOn(!profileState.wearKeepScreenOn))
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.wear_keep_screen_on),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            stringResource(R.string.wear_keep_screen_on_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = profileState.wearKeepScreenOn,
                        onCheckedChange = { viewModel.onEvent(ProfileEvent.ToggleWearKeepScreenOn(it)) }
                    )
                }
            }
            subCard(onClick = {
                viewModel.onEvent(ProfileEvent.ToggleInRestHints(!profileState.inRestHints))
            }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.in_rest_hints_wear),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = profileState.inRestHints,
                        onCheckedChange = {
                            viewModel.onEvent(ProfileEvent.ToggleInRestHints(it))
                        }
                    )
                }
            }
            // retro-compatibility to people who have this enabled without developer options
            val tempoEnabled = profileState.wearSupportsTempoRom == true
            if (
                tempoEnabled &&
                !profileState.developerMode &&
                profileState.tempoRomTracking
            ) {
                subCard(onClick = {
                    if (tempoEnabled) {
                        viewModel.onEvent(
                            ProfileEvent.ToggleTempoRomTracking(
                                !profileState.tempoRomTracking
                            )
                        )
                    }
                }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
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
            }
        }
    }
}
