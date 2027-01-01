package agdesigns.elevatefitness.ui.screens.workout.components

import agdesigns.elevatefitness.ui.common.LabelTooltip
import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import agdesigns.elevatefitness.utils.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect


@Composable
fun NotificationPermission(
    hasPromotedNotificationAccess: Boolean,
    canAsk: Boolean,
    onDontAskAgain: () -> Unit,
    refreshPromotedNotificationAccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isGranted by remember { mutableStateOf(context.canPostNotifications()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted = context.canPostNotifications() }
    val initialStateIsGranted = rememberSaveable { isGranted }
    var hasNormalBeenClosed by rememberSaveable {
        mutableStateOf(false)
    }
    var hasPromotedBeenClosed by rememberSaveable {
        mutableStateOf(false)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        // it can also be changed from the settings
        isGranted = context.canPostNotifications()
        refreshPromotedNotificationAccess()
    }
    if (!isGranted && canAsk && !hasNormalBeenClosed) {
        NotificationPermissionCard(
            onGrantClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onClose = {
                hasNormalBeenClosed = true
            },
            onDontAskAgain = onDontAskAgain,
            titleText = stringResource(R.string.enable_ongoing_workout_notifications_title),
            infoText = stringResource(R.string.enable_ongoing_workout_notifications_info),
            modifier = modifier
                .fillMaxWidth()
        )
    }
    val promotedNotificationsIntent = remember {
        Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }
    // on some devices with android 16+ trying to open this intent results in ActivityNotFoundException
    val canAskForPromotedNotification = remember {
        promotedNotificationsIntent.resolveActivity(context.packageManager) != null
    }
    if (
        !hasPromotedBeenClosed &&
        initialStateIsGranted != true &&
        isGranted &&
        !hasPromotedNotificationAccess &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
        canAskForPromotedNotification
    ) {
        NotificationPermissionCard(
            onGrantClick = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }

                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                } else {
                    Log.w("NotificationPermission", "No activity found to handle intent for promotion intent")
                }
                Unit
            },
            onClose = {
                hasPromotedBeenClosed = true
            },
            onDontAskAgain = null,
            titleText = stringResource(R.string.enable_live_notification_title),
            infoText = stringResource(R.string.enable_live_notification_info),
            modifier = modifier
                .fillMaxWidth()
        )
    }
}

// The permission does not exist below Android 13, where notifications don't need one
private fun Context.canPostNotifications() =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

@Composable
private fun NotificationPermissionCard(
    onGrantClick: () -> Unit,
    onClose: () -> Unit,
    titleText: String,
    infoText: String,
    modifier: Modifier = Modifier,
    onDontAskAgain: (() -> Unit)? = null
) {
    Card(
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = titleText,
                modifier = Modifier
                    .padding(16.dp)
                    .weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            LabelTooltip(stringResource(R.string.close_icon)) {
                IconButton(
                    onClose,
                    modifier = Modifier.padding(8.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Icon(
                        painterResource(sharedR.drawable.ic_close),
                        contentDescription = stringResource(R.string.close_icon)
                    )
                }
            }
        }
        Text(
            text = infoText,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.End
        ) {
            if (onDontAskAgain != null) {
                TextButton(onClick = { onDontAskAgain() }) {
                    Text(text = stringResource(R.string.don_t_ask_again))
                }
            }
            Button(onClick = onGrantClick) {
                Text(text = stringResource(R.string.request_notification_access_confirm))
            }
        }
    }
}