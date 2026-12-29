package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.readableContentWidth
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** Pages opened from the list of the "You" tab */
enum class ProfilePage(@StringRes val title: Int, @DrawableRes val icon: Int) {
    PERSONAL_DETAILS(R.string.personal_details_title, sharedR.drawable.ic_person),
    WEIGHT(R.string.weight_history_title, sharedR.drawable.ic_monitor_weight),
    MILESTONES(R.string.milestones_title, sharedR.drawable.ic_workspace_premium),
    TRAINING(R.string.training_title, sharedR.drawable.ic_fitness_center),
    GYMS(R.string.gyms_title, sharedR.drawable.ic_location_on),
    AI_COACH(R.string.ai_coach_title, sharedR.drawable.ic_auto_awesome),
    WATCH(R.string.watch_title, sharedR.drawable.ic_watch),
    APP(R.string.app_settings_title, sharedR.drawable.ic_settings),
    DATA_PRIVACY(R.string.data_privacy_title, sharedR.drawable.ic_shield),
    ABOUT(R.string.about_title, sharedR.drawable.ic_info),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfilePageScreen(
    page: ProfilePage,
    navigator: DestinationsNavigator,
    viewModel: ProfileViewModel = sharedProfileViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    ProfileOutcomes(state, viewModel, snackbarHostState)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                title = { Text(stringResource(page.title)) },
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
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (page == ProfilePage.WEIGHT) {
            WeightPage(state, viewModel, innerPadding)
            return@Scaffold
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .readableContentWidth()
                .padding(16.dp)
        ) {
            when (page) {
                ProfilePage.PERSONAL_DETAILS -> PersonalDetailsPage(state, viewModel)
                ProfilePage.WEIGHT -> Unit // has its own lazy list, see above
                ProfilePage.MILESTONES -> MilestonesPage(state)
                ProfilePage.TRAINING -> TrainingPage(state, viewModel)
                ProfilePage.GYMS -> GymsPage(state, navigator)
                ProfilePage.AI_COACH -> AiCoachPage(state, viewModel)
                ProfilePage.WATCH -> WatchPage(state, viewModel)
                ProfilePage.APP -> AppPage(state, viewModel)
                ProfilePage.DATA_PRIVACY -> DataPrivacyPage(state, viewModel)
                ProfilePage.ABOUT -> AboutPage(state, viewModel, snackbarHostState)
            }
        }
    }
}

/**
 * Messages and dialogs with the results of backups and exports. They can end after their page was
 * closed, so both the pages and the list of the tab show them (only one of the two at a time).
 */
@Composable
internal fun ProfileOutcomes(
    state: ProfileState,
    viewModel: ProfileViewModel,
    snackbarHostState: SnackbarHostState
) {
    val snackbarMessage = state.backupOutcome?.let { stringResource(it.textRes) }
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
        }
        viewModel.onEvent(ProfileEvent.ResetOutcomeMessage)
    }
    val weightImportMessage = state.weightImportOutcome?.let {
        when (it.imported) {
            null -> stringResource(R.string.weight_import_error)
            0 -> stringResource(R.string.weight_import_none)
            else -> pluralStringResource(R.plurals.weight_import_success, it.imported, it.imported)
        }
    }
    LaunchedEffect(weightImportMessage) {
        weightImportMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.onEvent(ProfileEvent.ResetWeightImportOutcome)
        }
    }
    val backfillMessage = state.healthConnectBackfillOutcome?.let {
        if (it.failed == 0)
            stringResource(R.string.health_connect_backfill_success)
        else
            pluralStringResource(R.plurals.health_connect_backfill_partial, it.exported, it.exported, it.failed)
    }
    LaunchedEffect(backfillMessage) {
        backfillMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.onEvent(ProfileEvent.ResetHealthConnectBackfillOutcome)
        }
    }
    if (state.databaseRestored) {
        // the restored data is only used after a restart: say it worked, then restart
        AlertDialog(
            onDismissRequest = { },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            icon = {
                Icon(painterResource(sharedR.drawable.ic_check_circle_filled), contentDescription = null)
            },
            title = { Text(stringResource(R.string.restore_success)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.settingsRestoreFailed) Text(stringResource(R.string.restore_settings_failed))
                    Text(stringResource(R.string.restore_restart_info))
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onEvent(ProfileEvent.RestartAfterRestore) }) {
                    Text(stringResource(R.string.restore_restart))
                }
            }
        )
    }
    // TODO: replace with an expansion of the integration subcard
    state.healthConnectBackfillOffer?.let { count ->
        AlertDialog(
            onDismissRequest = { viewModel.onEvent(ProfileEvent.DismissHealthConnectBackfill) },
            icon = {
                Icon(
                    painterResource(R.drawable.ic_health_connect_logo),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = Color.Unspecified
                )
            },
            title = { Text(stringResource(R.string.health_connect_backfill_title)) },
            text = {
                Text(pluralStringResource(R.plurals.health_connect_backfill_text, count, count))
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onEvent(ProfileEvent.ConfirmHealthConnectBackfill) }) {
                    Text(stringResource(R.string.health_connect_export))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onEvent(ProfileEvent.DismissHealthConnectBackfill) }) {
                    Text(stringResource(R.string.health_connect_backfill_not_now))
                }
            }
        )
    }
}

private val BackupOutcome.textRes: Int
    get() = when (this) {
        BackupOutcome.BACKUP_SUCCESS -> R.string.backup_success
        BackupOutcome.BACKUP_ERROR -> R.string.backup_error
        BackupOutcome.RESTORE_SUCCESS -> R.string.restore_success
        BackupOutcome.RESTORE_ERROR -> R.string.restore_error
        BackupOutcome.SENSOR_RECORDINGS_EXPORT_SUCCESS -> R.string.sensor_recordings_export_success
        BackupOutcome.SENSOR_RECORDINGS_EXPORT_ERROR -> R.string.sensor_recordings_export_error
    }
