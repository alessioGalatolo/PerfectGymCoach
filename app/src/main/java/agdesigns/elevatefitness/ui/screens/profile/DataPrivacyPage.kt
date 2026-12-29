package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.utils.formatDate
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.AutoBackupInterval
import agdesigns.elevatefitness.data.HealthConnectStatus
import agdesigns.elevatefitness.data.OldBackupFile
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.ConnectedToggleButtonGroup
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.HealthConnectRequest
import agdesigns.elevatefitness.ui.common.installHealthConnect
import agdesigns.elevatefitness.ui.common.openHealthConnectSettings
import agdesigns.elevatefitness.ui.common.rememberHealthConnectRequester
import agdesigns.elevatefitness.utils.AUTO_BACKUPS_KEPT
import agdesigns.elevatefitness.utils.AutoBackupFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import kotlin.time.Clock
import agdesigns.elevatefitness.shared.toLocalDate

@Composable
internal fun DataPrivacyPage(state: ProfileState, viewModel: ProfileViewModel) {
    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(ProfileEvent.RefreshHealthConnectStatus(offerBackfill = true))
        viewModel.onEvent(ProfileEvent.RefreshAutoBackup)
        onPauseOrDispose {}
    }
    if (state.healthConnect.isAvailable || state.healthConnect.needsInstall) {
        PageSection(title = stringResource(R.string.integrations_title)) {
            HealthConnectContent(state, viewModel)
        }
    }
    PageSection(title = stringResource(R.string.backup_and_restore)) {
        BackupContent(state, viewModel)
    }
    PageSection(title = stringResource(R.string.privacy_title)) {
        CrashReportsContent(state, viewModel)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HealthConnectContent(state: ProfileState, viewModel: ProfileViewModel) {
    val context = LocalContext.current
    val status = state.healthConnect
    val requestHealthConnect = rememberHealthConnectRequester(status) { syncWeight ->
        viewModel.onEvent(ProfileEvent.HealthConnectPermissionsResult(syncWeight))
    }
    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        subCard {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painterResource(R.drawable.ic_health_connect_logo),
                        contentDescription = null,
                        modifier = Modifier
                            .size(64.dp)
                            .padding(end = 8.dp),
                        tint = Color.Unspecified
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.health_connect_title),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            stringResource(
                                when {
                                    status.needsInstall -> R.string.health_connect_install_info
                                    !status.isConnected -> R.string.health_connect_info
                                    status.canExportSessions && status.canExportCalories ->
                                        R.string.health_connect_connected
                                    status.canExportSessions -> R.string.health_connect_connected_no_calories
                                    status.canExportCalories -> R.string.health_connect_connected_only_calories
                                    else -> R.string.health_connect_connected_no_workouts
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (status.needsInstall) {
                        TextButton(onClick = { installHealthConnect(context) }) {
                            Text(stringResource(R.string.health_connect_install))
                        }
                    } else if (status.isConnected) {
                        Icon(
                            painterResource(sharedR.drawable.ic_check_circle_filled),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        TextButton(onClick = { requestHealthConnect(HealthConnectRequest.CONNECT) }) {
                            Text(stringResource(R.string.health_connect_connect))
                        }
                    }
                }
                if (status.isConnected) {
                    HealthConnectPermissions(status)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .toggleable(
                                value = status.isWeightSyncActive,
                                role = Role.Switch,
                                onValueChange = { enable ->
                                    if (enable) requestHealthConnect(HealthConnectRequest.WEIGHT)
                                    else viewModel.onEvent(ProfileEvent.DisableHealthConnectWeightSync)
                                }
                            )
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.health_connect_weight_sync),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                stringResource(
                                    when {
                                        !status.isWeightSyncActive || (status.canReadWeight && status.canWriteWeight) ->
                                            R.string.health_connect_weight_sync_info
                                        status.canReadWeight -> R.string.health_connect_weight_sync_read_only
                                        else -> R.string.health_connect_weight_sync_write_only
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = status.isWeightSyncActive,
                            onCheckedChange = null
                        )
                    }
                    TextButton(
                        onClick = { openHealthConnectSettings(context) },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(stringResource(R.string.health_connect_manage_permissions))
                    }
                }
                state.healthConnectBackfillProgress?.let { progress ->
                    Text(
                        stringResource(
                            R.string.health_connect_backfill_progress,
                            progress.done,
                            progress.total
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                    )
                    LinearWavyProgressIndicator(
                        progress = { progress.done.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** What Health Connect allows and what it does not, one permission per row. */
@Composable
private fun HealthConnectPermissions(status: HealthConnectStatus) {
    Column(Modifier.padding(vertical = 8.dp)) {
        PermissionStatusRow(R.string.health_connect_status_workouts, status.canExportSessions)
        PermissionStatusRow(R.string.health_connect_status_calories, status.canExportCalories)
        PermissionStatusRow(R.string.health_connect_status_read_weight, status.canReadWeight)
        PermissionStatusRow(R.string.health_connect_status_write_weight, status.canWriteWeight)
        // useless without reading the weight, and missing in older versions of Health Connect
        if (status.isPastDataSupported && status.canReadWeight) {
            PermissionStatusRow(
                R.string.health_connect_status_past_weights,
                HealthConnectStatus.READ_PAST_DATA in status.granted
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(@StringRes label: Int, allowed: Boolean) {
    // every permission is optional: a missing one is not shown as an error
    val color = if (allowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            // read as one: "Save workouts, Allowed"
            .semantics(mergeDescendants = true) {}
    ) {
        Icon(
            painterResource(if (allowed) sharedR.drawable.ic_check_circle_filled else sharedR.drawable.ic_remove),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp)
        )
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(
            stringResource(
                if (allowed) R.string.health_connect_status_allowed
                else R.string.health_connect_status_not_allowed
            ),
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupContent(state: ProfileState, viewModel: ProfileViewModel) {
    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(mimeType = AutoBackupFile.MIME_TYPE)
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ExportBackup(it)) }
    }
    val openBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ImportBackup(it)) }
    }
    val openOtherFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        // the dialog is still there if nothing was chosen
        uri?.let { viewModel.onEvent(ProfileEvent.CompleteRestore(it)) }
    }
    state.incompleteRestore?.let { incomplete ->
        IncompleteRestoreDialog(
            incomplete = incomplete,
            onChooseFile = { openOtherFile.launch(arrayOf("*/*")) },
            onRestoreAnyway = { viewModel.onEvent(ProfileEvent.CompleteRestore(null)) },
            onCancel = { viewModel.onEvent(ProfileEvent.CancelRestore) }
        )
    }
    val chooseAutoBackupFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.EnableAutoBackup(it)) }
    }
    GroupedCard(colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        subCard {
            Text(
                stringResource(R.string.backup_restore_info),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            val lastBackup = state.lastBackup
            if (lastBackup != null || state.isBackupDue) {
                Text(
                    if (lastBackup != null)
                        stringResource(R.string.last_backup, lastBackup.toLocalDate().formatDate())
                    else stringResource(R.string.backup_never),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.isBackupDue) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        subCard {
            AutoBackupContent(state, viewModel, onChooseFolder = { chooseAutoBackupFolder.launch(null) })
        }
        subCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.manual_backup),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                if (state.isBackupLoading) {
                    CircularWavyProgressIndicator()
                } else {
                    Row {
                        TextButton(onClick = {
                            createBackup.launch("elevate-fitness-${Clock.System.now().toLocalDate()}.zip")
                        }) {
                            Text(stringResource(R.string.backup_export))
                        }
                        TextButton(onClick = {
                            // any file: older versions of the app exported a .db and a .json
                            openBackup.launch(arrayOf("*/*"))
                        }) {
                            Text(stringResource(R.string.backup_import))
                        }
                    }
                }
            }
        }
    }
}

/** Older versions of the app saved a backup as two files: asks for the one still missing. */
@Composable
private fun IncompleteRestoreDialog(
    incomplete: IncompleteRestore,
    onChooseFile: () -> Unit,
    onRestoreAnyway: () -> Unit,
    onCancel: () -> Unit
) {
    val needsSettings = incomplete.missing == OldBackupFile.SETTINGS
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(stringResource(
                if (needsSettings) R.string.restore_missing_settings_title
                else R.string.restore_missing_workouts_title
            ))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (incomplete.wrongFile) {
                    Text(
                        stringResource(R.string.restore_wrong_file),
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(stringResource(
                    if (needsSettings) R.string.restore_missing_settings_text
                    else R.string.restore_missing_workouts_text
                ))
                TextButton(onClick = onRestoreAnyway) {
                    Text(stringResource(
                        if (needsSettings) R.string.restore_only_workouts
                        else R.string.restore_only_settings
                    ))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onChooseFile) { Text(stringResource(R.string.restore_choose_file)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AutoBackupContent(state: ProfileState, viewModel: ProfileViewModel, onChooseFolder: () -> Unit) {
    val autoBackup = state.autoBackup
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = autoBackup != null,
                    enabled = !state.isAutoBackupLoading,
                    role = Role.Switch,
                    // it is on only once a folder is chosen
                    onValueChange = { enable ->
                        if (enable) onChooseFolder()
                        else viewModel.onEvent(ProfileEvent.DisableAutoBackup)
                    }
                )
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.auto_backup),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    stringResource(R.string.auto_backup_info, AUTO_BACKUPS_KEPT),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            if (state.isAutoBackupLoading) CircularWavyProgressIndicator()
            else Switch(checked = autoBackup != null, onCheckedChange = null)
        }
        if (autoBackup != null) {
            ConnectedToggleButtonGroup(
                options = AutoBackupInterval.entries,
                selected = autoBackup.interval,
                onSelect = { viewModel.onEvent(ProfileEvent.SetAutoBackupInterval(it)) },
                label = { stringResource(it.displayRes) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    when {
                        autoBackup.folderName == null -> stringResource(R.string.auto_backup_folder_missing)
                        autoBackup.lastFailed -> stringResource(R.string.auto_backup_failed, autoBackup.folderName)
                        else -> stringResource(R.string.auto_backup_folder, autoBackup.folderName)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (autoBackup.needsAttention) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onChooseFolder, enabled = !state.isAutoBackupLoading) {
                    Text(stringResource(R.string.auto_backup_change_folder))
                }
            }
        }
    }
}

@Composable
private fun CrashReportsContent(profileState: ProfileState, viewModel: ProfileViewModel) {
    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        subCard(
            onClick = {
                viewModel.onEvent(ProfileEvent.ToggleCrashReporting(
                    !profileState.crashReporting
                ))
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.send_crash_reports),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.send_crash_reports_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = profileState.crashReporting,
                    onCheckedChange = {
                        viewModel.onEvent(ProfileEvent.ToggleCrashReporting(it))
                    }
                )
            }
        }
    }
}
