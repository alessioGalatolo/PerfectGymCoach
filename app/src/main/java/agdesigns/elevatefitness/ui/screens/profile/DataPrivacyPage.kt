package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.HealthConnectPermissionsDialog
import agdesigns.elevatefitness.ui.common.HealthConnectRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.launch

@Composable
internal fun DataPrivacyPage(state: ProfileState, viewModel: ProfileViewModel) {
    if (state.isHealthConnectAvailable) {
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
    val healthConnectPermissionsLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.onEvent(ProfileEvent.HealthConnectPermissionsResult)
    }
    // permissions are explained before Health Connect asks for them
    var showPermissionsDialog by rememberSaveable { mutableStateOf(false) }
    var showWeightPermissionsDialog by rememberSaveable { mutableStateOf(false) }
    val requestHealthConnect: (HealthConnectRequest) -> Unit = { request ->
        showPermissionsDialog = false
        showWeightPermissionsDialog = false
        viewModel.onEvent(ProfileEvent.SetHealthConnectWeightSync(request.syncWeight))
        healthConnectPermissionsLauncher.launch(request.permissions(context))
    }
    if (showPermissionsDialog) {
        HealthConnectPermissionsDialog(
            onConfirm = requestHealthConnect,
            onDismiss = { showPermissionsDialog = false },
            offerWeight = true
        )
    }
    if (showWeightPermissionsDialog) {
        HealthConnectPermissionsDialog(
            onConfirm = requestHealthConnect,
            onDismiss = { showWeightPermissionsDialog = false },
            weightOnly = true
        )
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
                            if (state.hasHealthConnectPermissions)
                                stringResource(R.string.health_connect_connected)
                            else if (state.hasSomeHealthConnectPermissions)
                                stringResource(R.string.health_connect_problems)
                            else
                                stringResource(R.string.health_connect_info),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.hasHealthConnectPermissions) {
                        Icon(
                            painterResource(sharedR.drawable.ic_check_circle_filled),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        TextButton(onClick = { showPermissionsDialog = true }) {
                            Text(stringResource(R.string.health_connect_connect))
                        }
                    }
                }
                if (state.hasHealthConnectPermissions) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .toggleable(
                                value = state.healthConnectWeightSync,
                                role = Role.Switch,
                                onValueChange = { enable ->
                                    if (enable) showWeightPermissionsDialog = true
                                    else viewModel.onEvent(ProfileEvent.SetHealthConnectWeightSync(false))
                                }
                            )
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.health_connect_weight_sync),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                stringResource(R.string.health_connect_weight_sync_info),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = state.healthConnectWeightSync,
                            onCheckedChange = null
                        )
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupContent(state: ProfileState, viewModel: ProfileViewModel) {
    val createDocForDbBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(mimeType = "application/x-sqlite3")
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ExportDatabase(it)) }
    }

    val openDocForDbRestore = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ImportDatabase(it)) }
    }
    val createDocForPreferencesBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(mimeType = "application/json")
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ExportPreferences(uri)) }
    }
    val openDocForPreferencesRestore = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.onEvent(ProfileEvent.ImportPreferences(it)) }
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
                        stringResource(R.string.last_backup, lastBackup.toLocalDate().localized())
                    else stringResource(R.string.backup_never),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.isBackupDue) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        subCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.plans_and_workouts),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.isBackupLoading) {
                    CircularWavyProgressIndicator()
                } else {
                    Row {
                        TextButton(onClick = {
                            createDocForDbBackup.launch("backup.db")
                        }) {
                            Text(stringResource(R.string.backup_export))
                        }
                        TextButton(onClick = {
                            openDocForDbRestore.launch(
                                arrayOf(
                                    "application/x-sqlite3",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        }) {
                            Text(stringResource(R.string.backup_import))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.preferences),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.isPreferencesBackupLoading) {
                    CircularWavyProgressIndicator()
                } else {
                    Row {
                        TextButton(onClick = {
                            createDocForPreferencesBackup.launch("settings.preferences_pb")
                        }) {
                            Text(stringResource(R.string.backup_export))
                        }
                        TextButton(onClick = {
                            openDocForPreferencesRestore.launch(
                                arrayOf(
                                    "application/json",
                                    "application/octet-stream",
                                    "*/*"
                                )
                            )
                        }) {
                            Text(stringResource(R.string.backup_import))
                        }
                    }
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
