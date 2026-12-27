package agdesigns.elevatefitness.presentation.screens.home

import android.app.AlarmManager
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.presentation.screens.common.OneHandedActionIndicator
import agdesigns.elevatefitness.presentation.screens.common.oneHandedAction
import agdesigns.elevatefitness.presentation.screens.common.rememberOneHandedAction
import androidx.compose.foundation.interaction.MutableInteractionSource
import agdesigns.elevatefitness.BuildConfig

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.datastore.ShownRationaleStatus
import agdesigns.elevatefitness.presentation.screens.SCALING_LIST_PADDING_VALUES
import agdesigns.elevatefitness.presentation.screens.home.components.PermissionRequiredScreen
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ListHeader
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.wear.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.wear.compose.material3.FilledTonalButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OpenOnPhoneDialog
import androidx.wear.compose.material3.OpenOnPhoneDialogDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.openOnPhoneDialogCurvedText
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.launch

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun Home(
    openWorkoutScreen: () -> Unit,
    // asked by the widget
    programToStart: Long? = null,
    onProgramStartHandled: () -> Unit = {},
    // the phone started a workout: open it as soon as the permissions have been asked
    openWorkoutAfterPermissions: Boolean = false,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val homeState by viewModel.state.collectAsState()
    val activeWorkout by viewModel.activeWorkout.collectAsState(false)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val remoteActivityHelper = RemoteActivityHelper(context)
    val getAppIntent = Intent(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        data = "market://details?id=agdesigns.elevatefitness".toUri()
    }
    val openAppIntent = Intent(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        data = "${BuildConfig.PHONE_SCHEME}://autoopenworkout".toUri()
    }
    val resumeWorkoutIntent = Intent(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        data = "${BuildConfig.PHONE_SCHEME}://resumeworkout".toUri()
    }
    // the phone starts the workout right away, then the watch follows it (see activeWorkout)
    fun startWorkoutIntent(programId: Long) = Intent(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        data = "${BuildConfig.PHONE_SCHEME}://workout/$programId?start=true".toUri()
    }

    // refresh whenever home is shown: e.g., the upcoming program changes after a workout
    LifecycleResumeEffect(Unit) {
        viewModel.onEvent(HomeEvent.LoadPrograms)
        onPauseOrDispose { }
    }
    var showConfirmation by remember { mutableStateOf(false) }
    LaunchedEffect(programToStart) {
        if (programToStart == null) return@LaunchedEffect
        // if it can't be started, home shows why (e.g., workout in progress, phone unreachable)
        if (viewModel.canStartProgram(programToStart)) {
            remoteActivityHelper.startRemoteActivity(startWorkoutIntent(programToStart))
            showConfirmation = true
        }
        onProgramStartHandled()
    }
    val text = OpenOnPhoneDialogDefaults.text
    val style = OpenOnPhoneDialogDefaults.curvedTextStyle
    val listState = rememberScalingLazyListState()

    val ambientModeManager = LocalAmbientModeManager.current
    val ambientMode = ambientModeManager?.currentAmbientMode ?: AmbientMode.Interactive

    ScreenScaffold(listState) {
        var hasCheckedAlarmPermission by remember { mutableStateOf(false) }
        RequestAlarmPermission(
            listState,
            viewModel,
            setHasCheckPermission = {
                hasCheckedAlarmPermission = true
            }
        )
        if (hasCheckedAlarmPermission) {
            var hasAskedForPermissions by rememberSaveable {
                mutableStateOf(false)
            }
            val canShowRationales by viewModel.canShowRationales.collectAsState(
                null
            )
            val permissions = rememberMultiplePermissionsState(
                viewModel.permissionsNeeded
            ) {
                hasAskedForPermissions = true
            }
            LaunchedEffect(Unit) {
                if (!permissions.allPermissionsGranted) {
                    permissions.launchMultiplePermissionRequest()
                } else {
                    hasAskedForPermissions = true
                }
            }
            if (hasAskedForPermissions &&
                !permissions.allPermissionsGranted &&
                canShowRationales?.isNotEmpty() ?: true
            ) {
                // asked for permissions, some were denied, but we can show rationales
                PermissionRequiredScreen(
                    listState,
                    titleResId = R.string.permissions_explanation_title,
                    descResId = R.string.permissions_explanation,
                    onPermissionClick = {
                        permissions.launchMultiplePermissionRequest()
                    },
                    buttonLabelResId = R.string.show_permission,
                    onNotNowClick = {
                        for (permission in canShowRationales?.keys ?: emptyList()) {
                            scope.launch {
                                viewModel.permissionStateDataStore.setHasPreviouslyShownRationale(
                                    ShownRationaleStatus.HAS_SHOWN,
                                    permission = permission
                                )
                            }
                        }
                    }
                )
            } else if (hasAskedForPermissions) {
                if (homeState.incompatibleVersion) {
                    AlertDialog(
                        visible = homeState.incompatibleVersion,
                        icon = {
                            Icon(
                                painterResource(sharedR.drawable.ic_mobile_off),
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(
                                    ButtonDefaults.LargeIconSize
                                )
                            )
                        },
                        title = {
                            Text(
                                stringResource(R.string.phone_app_version_incompatible),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center
                            )
                        },
                        text = {
                            Text(stringResource(R.string.phone_app_version_incompatible_desc))
                        },
                        edgeButton = {
                            EdgeButton(onClick = {
                                viewModel.onEvent(HomeEvent.RetryVersionCheck)
                            }) {
                                Text(stringResource(R.string.retriable_error_retry))
                            }
                        },
                        onDismissRequest = {}
                    )
                } else {
                    OpenOnPhoneDialog(
                        visible = showConfirmation,
                        onDismissRequest = { showConfirmation = false },
                        curvedText = {
                            openOnPhoneDialogCurvedText(
                                text = text,
                                style = style
                            )
                        }
                    )
                    LaunchedEffect(activeWorkout, openWorkoutAfterPermissions) {
                        if (activeWorkout || openWorkoutAfterPermissions) {
                            openWorkoutScreen()
                        }
                    }
                    LaunchedEffect(Unit) {
                        // PermissionRequiredScreen shares the same state, if we begin with that screen and scroll
                        // then we should scroll back before showing the actual screen
                        listState.scrollToItem(0)
                    }
                    ScalingLazyColumn(
                        state = listState,
                        contentPadding = SCALING_LIST_PADDING_VALUES,
                        // param below will avoid having the last element scroll all the way to the center
                        // but will create problems with google's review process
                        //                autoCentering = null
                    ) {
                        val programList = homeState.programList
                        // shown under every state but the fallback one, which has its own button
                        val openPhoneAppItem: () -> Unit = {
                            item {
                                TextButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        remoteActivityHelper.startRemoteActivity(openAppIntent)
                                        showConfirmation = true
                                    }
                                ) {
                                    Text(stringResource(R.string.open_phone_app), maxLines = 1)
                                }
                            }
                        }
                        if (homeState.loadingPrograms && programList == null) {
                            item {
                                CircularProgressIndicator(Modifier.size(32.dp))
                            }
                            item {
                                Text(
                                    text = stringResource(R.string.loading_programs),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                                )
                            }
                            openPhoneAppItem()
                        } else if (homeState.programsUnreachable) {
                            item {
                                Text(
                                    text = stringResource(R.string.phone_unreachable),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }
                            item {
                                FilledTonalButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { viewModel.onEvent(HomeEvent.LoadPrograms) },
                                    icon = { Icon(painterResource(sharedR.drawable.ic_refresh), null) },
                                    label = { Text(stringResource(R.string.retriable_error_retry)) }
                                )
                            }
                            openPhoneAppItem()
                        } else if (programList != null && programList.workoutInProgress) {
                            // starting another workout would replace the one on the phone
                            item {
                                Text(
                                    text = stringResource(R.string.workout_in_progress_on_phone),
                                    textAlign = TextAlign.Center
                                )
                            }
                            item {
                                Spacer(Modifier.height(16.dp))
                            }
                            item {
                                Button(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        remoteActivityHelper.startRemoteActivity(resumeWorkoutIntent)
                                        showConfirmation = true
                                    },
                                    icon = {
                                        Icon(painterResource(sharedR.drawable.ic_play_arrow_filled), null)
                                    },
                                    label = { Text(stringResource(R.string.resume_workout)) }
                                )
                            }
                            openPhoneAppItem()
                        } else if (programList != null && programList.programsCount > 0) {
                            item {
                                ListHeader {
                                    Text(
                                        stringResource(R.string.start_workout_title),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            // the upcoming program first, then the following ones in plan order
                            val nextIndex = programList.programsList.indexOfFirst { it.isNext }
                                .coerceAtLeast(0)
                            val programs = programList.programsList.drop(nextIndex) +
                                    programList.programsList.take(nextIndex)
                            items(programs.size) { index ->
                                val program = programs[index]
                                val exerciseCount = program.exerciseNamesCount
                                val startAction = rememberOneHandedAction()
                                val startInteractionSource = remember { MutableInteractionSource() }
                                val onStart = {
                                    remoteActivityHelper.startRemoteActivity(
                                        startWorkoutIntent(program.programId)
                                    )
                                    showConfirmation = true
                                }
                                Button(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            // the double pinch starts the upcoming workout
                                            if (program.isNext) Modifier.oneHandedAction(
                                                startAction,
                                                label = program.name,
                                                interactionSource = startInteractionSource,
                                                onGesture = onStart
                                            ) else Modifier
                                        ),
                                    interactionSource = startInteractionSource,
                                    colors = if (program.isNext && ambientMode is AmbientMode.Interactive)
                                        ButtonDefaults.buttonColors()
                                    else
                                        ButtonDefaults.filledTonalButtonColors(),
                                    onClick = onStart,
                                    icon = if (program.isNext) {
                                        {
                                            OneHandedActionIndicator(startAction) {
                                                Icon(painterResource(sharedR.drawable.ic_play_arrow_filled), null)
                                            }
                                        }
                                    } else null,
                                    secondaryLabel = {
                                        Text(
                                            (if (program.isNext)
                                                stringResource(R.string.up_next) + " · "
                                            else "") + pluralStringResource(
                                                R.plurals.exercise_count, exerciseCount, exerciseCount
                                            ),
                                            // "Up next · 7 exercises" does not fit one line
                                            maxLines = 2,
                                        )
                                    },
                                    label = {
                                        Text(program.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                )
                            }
                            openPhoneAppItem()
                        } else if (!homeState.workoutRunningFromPhone) {
                            item {
                                Text(
                                    text = stringResource(
                                        if (programList != null && programList.planName.isNotEmpty())
                                            R.string.no_programs_in_plan
                                        else
                                            R.string.no_workout_detected
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                            item {
                                Spacer(Modifier.height(16.dp))
                            }
                            item {
                                val openPhoneAction = rememberOneHandedAction()
                                val openPhoneInteractionSource = remember { MutableInteractionSource() }
                                val onOpenPhoneApp = {
                                    remoteActivityHelper.startRemoteActivity(
                                        openAppIntent
                                    )
                                    showConfirmation = true
                                }
                                Button(
                                    interactionSource = openPhoneInteractionSource,
                                    modifier = Modifier.oneHandedAction(
                                        openPhoneAction,
                                        label = stringResource(R.string.open_phone_app),
                                        interactionSource = openPhoneInteractionSource,
                                        onGesture = onOpenPhoneApp
                                    ),
                                    colors = if (ambientMode is AmbientMode.Interactive)
                                        ButtonDefaults.buttonColors()
                                    else
                                        ButtonDefaults.outlinedButtonColors(),
                                    border = if (ambientMode is AmbientMode.Ambient)
                                        ButtonDefaults.outlinedButtonBorder(true)
                                    else null,
                                    onClick = onOpenPhoneApp
                                ) {
                                    OneHandedActionIndicator(openPhoneAction) {
                                        Icon(
                                            painterResource(if (ambientMode is AmbientMode.Interactive)
                                                sharedR.drawable.ic_mobile_filled
                                            else
                                                sharedR.drawable.ic_mobile),
                                            null
                                        )
                                    }
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                    Text(stringResource(R.string.open_phone_app))
                                }
                            }
                            if (homeState.phoneVersionInfo == null) {
                                // if we have info about the phone app version, it must be installed
                                // if we don't it may be either outdated or not installed
                                item {
                                    TextButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            remoteActivityHelper.startRemoteActivity(
                                                getAppIntent
                                            )
                                            showConfirmation = true
                                        }
                                    ) {
                                        Text(
                                            stringResource(R.string.get_phone_app),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


private fun launchPermissionsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    val uri = Uri.fromParts("package", context.packageName, null)
    intent.data = uri
    context.startActivity(intent)
}


// Coming back from the settings faster than this means that they crashed
private const val SETTINGS_CRASH_WINDOW_MILLIS = 2500L

@RequiresApi(Build.VERSION_CODES.S)
private fun launchExactAlarmSettings(context: Context, withPackage: Boolean) {
    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    if (withPackage) {
        intent.data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}


@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun RequestAlarmPermission(
    listState: ScalingLazyListState,
    viewModel: HomeViewModel,
    setHasCheckPermission: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasExactAlarm by viewModel.hasExactAlarm.collectAsState(null)

    LaunchedEffect(Unit) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(hasExactAlarm) {
        if (hasExactAlarm == true) {
            // Reset the status of having shown permission rationale.
            @SuppressLint("InlinedApi")
            viewModel.permissionStateDataStore.setHasPreviouslyShownRationale(
                ShownRationaleStatus.UNKNOWN,
                permission = Manifest.permission.SCHEDULE_EXACT_ALARM
            )
            setHasCheckPermission()
        }
    }
    // check on build version is not really necessary
    if (hasExactAlarm == false && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val hasPreviouslyShown by viewModel.permissionStateDataStore
            .hasPreviouslyShownRationale(Manifest.permission.SCHEDULE_EXACT_ALARM)
            .collectAsStateWithLifecycle(initialValue = ShownRationaleStatus.UNKNOWN)

        if (hasPreviouslyShown == ShownRationaleStatus.HAS_SHOWN) {
            // Rationale has been shown previously, but the user has decided not to grant permission
            // Right now, we just allow the user to continue using the app. One could ask for
            // permission again maybe...
            LaunchedEffect(hasPreviouslyShown) {
                setHasCheckPermission()
            }
        } else if (hasPreviouslyShown == ShownRationaleStatus.HAS_NOT_SHOWN) {
            // The settings of some watches (seen on Wear OS 7) crash when they get the package of the
            // app. The crash is in their process, so all we see is that we are back right away
            // without the permission: then open the list of all the apps, which works.
            var settingsOpenedAt by remember { mutableStateOf<Long?>(null) }
            var packageUriFailed by remember { mutableStateOf(false) }
            LifecycleResumeEffect(Unit) {
                settingsOpenedAt?.let { openedAt ->
                    settingsOpenedAt = null
                    val alarmManager = context.getSystemService(AlarmManager::class.java)
                    if (!alarmManager.canScheduleExactAlarms()) {
                        // Even if it took longer, use the list the next time the button is pressed
                        packageUriFailed = true
                        if (SystemClock.elapsedRealtime() - openedAt < SETTINGS_CRASH_WINDOW_MILLIS) {
                            launchExactAlarmSettings(context, withPackage = false)
                        }
                    }
                }
                onPauseOrDispose { }
            }
            // First launch of permissions, show the permission request without any rationale.
            PermissionRequiredScreen(
                listState,
                titleResId = R.string.permission_exact_alarm_title,
                descResId = R.string.permission_request_alarm,
                onPermissionClick = {
                    if (!packageUriFailed) settingsOpenedAt = SystemClock.elapsedRealtime()
                    launchExactAlarmSettings(context, withPackage = !packageUriFailed)
                },
                buttonLabelResId = R.string.show_settings,
                onNotNowClick = { scope.launch {
                    viewModel.permissionStateDataStore.setHasPreviouslyShownRationale(
                        ShownRationaleStatus.HAS_SHOWN,
                        permission = Manifest.permission.SCHEDULE_EXACT_ALARM
                    )
                    setHasCheckPermission()
                } }
            )
        }
    }
}