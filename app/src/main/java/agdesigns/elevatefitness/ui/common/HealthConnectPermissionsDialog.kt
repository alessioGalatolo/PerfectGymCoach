package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.HealthConnectStatus
import agdesigns.elevatefitness.shared.R as sharedR
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import agdesigns.elevatefitness.utils.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.LifecycleResumeEffect

/** What a screen needs from Health Connect, see [rememberHealthConnectRequester]. */
enum class HealthConnectRequest {
    // everything, the user picks what to use (weight sync is off by default)
    CONNECT,
    // export workouts only
    WORKOUTS,
    // weight sync only
    WEIGHT,
    // weights older than what Health Connect gives by default, weight sync is already on
    PAST_WEIGHTS
}

private const val TAG = "HealthConnect"

/** Opens Health Connect, where all the permissions of the app can be changed. */
fun openHealthConnectSettings(context: Context) {
    try {
        context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
    } catch (e: ActivityNotFoundException) {
        Log.e(TAG, "Could not open Health Connect", e)
    }
}

/** Opens the page of Health Connect in the Play Store, only for Android 13 and lower. */
fun installHealthConnect(context: Context) {
    val id = "com.google.android.apps.healthdata"
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, "market://details?id=$id&url=healthconnect%3A%2F%2Fonboarding".toUri())
        )
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$id".toUri())
            )
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "Could not open the Play Store", e)
        }
    }
}

/**
 * Asks for the permissions of Health Connect: explains them, launches the request and, when Health
 * Connect refuses to show it (it does after a permission was denied twice, without telling the
 * user), offers to open its settings instead.
 *
 * Call it at the top of a screen and not in an item of a lazy list, which can be disposed before
 * the result arrives. [onResult] is called once per request, also if nothing was granted, with
 * whether the user asked for weight sync: read the status again there. The returned function
 * starts a request.
 */
@Composable
fun rememberHealthConnectRequester(
    status: HealthConnectStatus,
    onResult: (syncWeight: Boolean) -> Unit
): (HealthConnectRequest) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val currentStatus by rememberUpdatedState(status)
    val currentOnResult by rememberUpdatedState(onResult)
    // saved, as the activity can be recreated while Health Connect is showing
    var explained by rememberSaveable { mutableStateOf<HealthConnectRequest?>(null) }
    var syncWeight by rememberSaveable { mutableStateOf(false) }
    // requested permissions that Health Connect may refuse to ask for
    var maybeBlocked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var showBlocked by rememberSaveable { mutableStateOf(false) }
    var settingsOpened by rememberSaveable { mutableStateOf(false) }

    fun canAskAgain(permission: String) =
        activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    val launcher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        // a permission that was just denied changes this from false to true (first time) or from
        // true to false (second time). If it was and stays false the user did not choose anything
        if (granted.isEmpty() && maybeBlocked.any { !canAskAgain(it) }) showBlocked = true
        else currentOnResult(syncWeight)
    }
    // the settings do not return a result
    LifecycleResumeEffect(Unit) {
        if (settingsOpened) {
            settingsOpened = false
            currentOnResult(syncWeight)
        }
        onPauseOrDispose {}
    }

    fun launch(permissions: Set<String>, withWeight: Boolean) {
        syncWeight = withWeight
        // denied permissions can block the whole request, so never ask for more than needed
        val missing = permissions - currentStatus.granted
        if (missing.isEmpty()) {
            currentOnResult(withWeight)
            return
        }
        maybeBlocked = missing.filterNot(::canAskAgain)
        try {
            launcher.launch(missing)
        } catch (e: ActivityNotFoundException) {
            Log.e(TAG, "Could not request the permissions", e)
            showBlocked = true
        }
    }

    explained?.let { request ->
        HealthConnectPermissionsDialog(
            request = request,
            status = status,
            onConfirm = { permissions, withWeight ->
                explained = null
                launch(permissions, withWeight)
            },
            onDismiss = { explained = null }
        )
    }
    if (showBlocked) {
        HealthConnectBlockedDialog(
            onOpenSettings = {
                showBlocked = false
                settingsOpened = true
                openHealthConnectSettings(context)
            },
            onDismiss = {
                showBlocked = false
                currentOnResult(syncWeight)
            }
        )
    }
    return { request ->
        val current = currentStatus
        when {
            // already allowed, e.g. from the settings of Health Connect: nothing to ask
            request == HealthConnectRequest.WEIGHT && current.canSyncWeight -> currentOnResult(true)
            request == HealthConnectRequest.WORKOUTS && current.canExportSessions &&
                    current.canExportCalories -> currentOnResult(false)
            else -> explained = request
        }
    }
}

/**
 * Tells what each Health Connect permission is used for, before Health Connect's own screen asks
 * for them. The user can leave out what they do not want.
 */
@Composable
private fun HealthConnectPermissionsDialog(
    request: HealthConnectRequest,
    status: HealthConnectStatus,
    onConfirm: (permissions: Set<String>, syncWeight: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val withWorkouts = request == HealthConnectRequest.CONNECT || request == HealthConnectRequest.WORKOUTS
    val offerSessions = withWorkouts && !status.canExportSessions
    val offerCalories = withWorkouts && !status.canExportCalories
    val offerWeight = request == HealthConnectRequest.CONNECT && !status.isWeightSyncActive
    var exportSessions by rememberSaveable { mutableStateOf(true) }
    var exportCalories by rememberSaveable { mutableStateOf(true) }
    var syncWeight by rememberSaveable { mutableStateOf(false) }

    val withWeight = request == HealthConnectRequest.WEIGHT || (offerWeight && syncWeight)
    val permissions = buildSet {
        if (offerSessions && exportSessions) add(HealthConnectStatus.WRITE_SESSIONS)
        if (offerCalories && exportCalories) add(HealthConnectStatus.WRITE_CALORIES)
        if (withWeight) addAll(HealthConnectStatus.WEIGHT_PERMISSIONS)
        if (withWeight || request == HealthConnectRequest.PAST_WEIGHTS) addAll(status.pastDataPermissions)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { HealthConnectLogo() },
        title = {
            Text(
                stringResource(
                    when (request) {
                        HealthConnectRequest.PAST_WEIGHTS -> R.string.weight_import_title
                        HealthConnectRequest.WEIGHT -> R.string.health_connect_weight_sync
                        else -> R.string.health_connect_permissions_title
                    }
                )
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    stringResource(
                        if (withWorkouts) R.string.health_connect_permissions_intro_optional
                        else R.string.health_connect_permissions_intro
                    )
                )
                if (offerSessions) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_fitness_center,
                        title = stringResource(R.string.health_connect_permission_exercise),
                        reason = stringResource(R.string.health_connect_permission_exercise_reason),
                        checked = exportSessions,
                        onCheckedChange = { exportSessions = it }
                    )
                }
                if (offerCalories) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_local_fire_department,
                        title = stringResource(R.string.health_connect_permission_calories),
                        reason = stringResource(R.string.health_connect_permission_calories_reason),
                        checked = exportCalories,
                        onCheckedChange = { exportCalories = it }
                    )
                }
                if (request == HealthConnectRequest.WEIGHT || offerWeight) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_monitor_weight,
                        title = stringResource(R.string.health_connect_permission_weight),
                        reason = stringResource(R.string.health_connect_permission_weight_reason),
                        // when connecting, weight sync is opt-in
                        checked = if (offerWeight) syncWeight else null,
                        onCheckedChange = { syncWeight = it }
                    )
                }
                if (HealthConnectStatus.READ_PAST_DATA in permissions) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_history,
                        title = stringResource(R.string.health_connect_permission_past_data),
                        reason = stringResource(R.string.health_connect_permission_past_data_reason)
                    )
                }
                Text(
                    stringResource(R.string.health_connect_permissions_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(permissions, withWeight) },
                enabled = permissions.isNotEmpty()
            ) {
                Text(stringResource(R.string.health_connect_permissions_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

/** Health Connect did not ask for the permissions, they can only be allowed from its settings. */
@Composable
private fun HealthConnectBlockedDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { HealthConnectLogo() },
        title = { Text(stringResource(R.string.health_connect_blocked_title)) },
        text = {
            Text(
                stringResource(R.string.health_connect_blocked_text, stringResource(R.string.app_name)),
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.health_connect_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    )
}

@Composable
private fun HealthConnectLogo() {
    Icon(
        painterResource(R.drawable.ic_health_connect_logo),
        contentDescription = null,
        modifier = Modifier.size(48.dp),
        tint = Color.Unspecified
    )
}

@Composable
private fun PermissionRow(
    @DrawableRes icon: Int,
    title: String,
    reason: String,
    checked: Boolean? = null,
    onCheckedChange: (Boolean) -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (checked != null) Modifier.toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onCheckedChange
                ) else Modifier
            )
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 16.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (checked != null) {
            // the whole row toggles it, so the switch itself is not focusable on its own
            Switch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}
