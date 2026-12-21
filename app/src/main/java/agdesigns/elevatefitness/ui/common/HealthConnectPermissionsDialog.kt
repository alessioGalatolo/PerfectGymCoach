package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.shared.R as sharedR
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** What the user chose in [HealthConnectPermissionsDialog], before Health Connect asks. */
enum class HealthConnectRequest {
    // export workouts, without weight sync
    WORKOUTS,
    // export workouts and sync the weight
    WORKOUTS_AND_WEIGHT,
    // only weight sync, workouts are already exported
    WEIGHT;

    val permissions: Set<String>
        get() = when (this) {
            WORKOUTS -> HealthConnectRepository.REQUIRED_PERMISSIONS
            WORKOUTS_AND_WEIGHT ->
                HealthConnectRepository.REQUIRED_PERMISSIONS + HealthConnectRepository.WEIGHT_PERMISSIONS
            WEIGHT -> HealthConnectRepository.WEIGHT_PERMISSIONS
        }

    val syncWeight: Boolean
        get() = this != WORKOUTS
}

/**
 * Tells what each Health Connect permission is used for, before Health Connect's own screen asks
 * for them. Weight sync is optional: with [offerWeight] the user can opt in here (off by default),
 * with [weightOnly] only the weight permissions are explained, e.g. when turning sync on later.
 */
@Composable
fun HealthConnectPermissionsDialog(
    onConfirm: (HealthConnectRequest) -> Unit,
    onDismiss: () -> Unit,
    offerWeight: Boolean = false,
    weightOnly: Boolean = false,
) {
    var syncWeight by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painterResource(R.drawable.ic_health_connect_logo),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = Color.Unspecified
            )
        },
        title = {
            Text(
                stringResource(
                    if (weightOnly) R.string.health_connect_weight_sync
                    else R.string.health_connect_permissions_title
                )
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(stringResource(R.string.health_connect_permissions_intro))
                if (!weightOnly) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_fitness_center,
                        title = stringResource(R.string.health_connect_permission_exercise),
                        reason = stringResource(R.string.health_connect_permission_exercise_reason)
                    )
                    PermissionRow(
                        icon = sharedR.drawable.ic_local_fire_department,
                        title = stringResource(R.string.health_connect_permission_calories),
                        reason = stringResource(R.string.health_connect_permission_calories_reason)
                    )
                }
                if (weightOnly || offerWeight) {
                    PermissionRow(
                        icon = sharedR.drawable.ic_monitor_weight,
                        title = stringResource(
                            if (weightOnly) R.string.health_connect_permission_weight
                            else R.string.health_connect_permission_weight_optional
                        ),
                        reason = stringResource(R.string.health_connect_permission_weight_reason),
                        // when connecting, weight sync is opt-in
                        checked = if (weightOnly) null else syncWeight,
                        onCheckedChange = { syncWeight = it }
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
            TextButton(onClick = {
                onConfirm(
                    when {
                        weightOnly -> HealthConnectRequest.WEIGHT
                        offerWeight && syncWeight -> HealthConnectRequest.WORKOUTS_AND_WEIGHT
                        else -> HealthConnectRequest.WORKOUTS
                    }
                )
            }) {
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
