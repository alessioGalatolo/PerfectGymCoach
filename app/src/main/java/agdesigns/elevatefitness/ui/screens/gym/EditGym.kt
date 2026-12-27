package agdesigns.elevatefitness.ui.screens.gym

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.GymLocator
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.readableContentPadding
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.EditGymDestination
import agdesigns.elevatefitness.ui.navigation.PickGymLocationDestination
import kotlinx.coroutines.flow.filterNotNull
import agdesigns.elevatefitness.ui.screens.create_exercise.getEquipmentIcon
import agdesigns.elevatefitness.utils.plus
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.zacsweers.metrox.viewmodel.metroViewModel

/**
 * Full screen editor of a gym: name, equipment increments and, optionally, its location (used to
 * select it automatically when starting a workout). When [resultOwner] is set the id of the
 * saved gym is returned through [EditGymDestination.savedGymKey], so the caller can select it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditGym(
    navigator: DestinationsNavigator,
    gymId: Long,
    initialName: String,
    resultOwner: String?,
    viewModel: EditGymViewModel = metroViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val focusManager = LocalFocusManager.current
    var deleteDialogOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(gymId) { viewModel.onEvent(EditGymEvent.Init(gymId, initialName)) }
    // location picked on the map
    LaunchedEffect(Unit) {
        val picked = navigator.observeResult(PickGymLocationDestination.PICKED_LOCATION_KEY)
        picked.filterNotNull().collect { (latitude, longitude) ->
            picked.value = null
            viewModel.onEvent(EditGymEvent.SetLocation(latitude, longitude))
        }
    }

    val message = state.message?.let { stringResource(it.textRes) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.onEvent(EditGymEvent.MessageShown)
        }
    }

    val requestLocationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // approximate location (coarse only) is enough
        viewModel.onEvent(
            if (result.values.any { it }) EditGymEvent.SaveLocation
            else EditGymEvent.LocationPermissionDenied
        )
    }

    if (deleteDialogOpen) {
        AlertDialog(
            onDismissRequest = { deleteDialogOpen = false },
            icon = { Icon(painterResource(sharedR.drawable.ic_delete), contentDescription = null) },
            title = { Text(stringResource(R.string.delete_gym_question, state.name)) },
            text = { Text(stringResource(R.string.delete_gym_description)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteDialogOpen = false
                    viewModel.delete { navigator.navigateUp() }
                }) {
                    Text(stringResource(R.string.delete_gym), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogOpen = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    // Make top app bar opaque
    scrollBehavior.state.contentOffset = scrollBehavior.state.heightOffsetLimit

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(if (gymId == 0L) R.string.add_gym else R.string.edit_gym),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = { navigator.navigateUp() },
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    ) {
                        Icon(
                            painterResource(sharedR.drawable.ic_close),
                            contentDescription = stringResource(R.string.close_icon)
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        enabled = state.isLoaded && state.isValid,
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.save { savedId ->
                                if (resultOwner != null)
                                    navigator.observeResult(EditGymDestination.savedGymKey(resultOwner)).value = savedId
                                navigator.navigateUp()
                            }
                        },
                        modifier = Modifier.padding(4.dp)
                    ) {
                        Text(stringResource(R.string.save))
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        if (!state.isLoaded) return@Scaffold
        val unit = stringResource(if (state.imperialSystem) R.string.lb else R.string.kg)
        BoxWithConstraints {
            LazyColumn(
                contentPadding = readableContentPadding(maxWidth, innerPadding + PaddingValues(bottom = 16.dp)),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
            ) {
                item {
                    Column(Modifier.padding(32.dp)) {
                        OutlinedTextField(
                            value = state.name,
                            onValueChange = { viewModel.onEvent(EditGymEvent.UpdateName(it)) },
                            label = { Text(stringResource(R.string.gym_name)) },
                            placeholder = { Text(stringResource(R.string.gym_name_placeholder)) },
                            leadingIcon = {
                                Icon(painterResource(sharedR.drawable.ic_location_on), contentDescription = null)
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    SectionCard(shape = sectionShape(first = true, last = false)) {
                        SectionHeader(
                            title = stringResource(R.string.equipment_increments_title),
                            subtitle = stringResource(R.string.gym_increments_description),
                            action = if (state.usesDefaultIncrements) null else {
                                {
                                    TextButton(onClick = { viewModel.onEvent(EditGymEvent.ResetIncrements) }) {
                                        Text(stringResource(R.string.use_default_increments))
                                    }
                                }
                            }
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            GYM_EQUIPMENT.forEachIndexed { index, equipment ->
                                IncrementRow(
                                    equipment = equipment,
                                    value = state.increments[equipment].orEmpty(),
                                    unit = unit,
                                    isLast = index == GYM_EQUIPMENT.lastIndex,
                                    onValueChange = {
                                        viewModel.onEvent(EditGymEvent.UpdateIncrement(equipment, it))
                                    }
                                )
                            }
                        }
                    }
                }
                item {
                    SectionCard(shape = sectionShape(first = false, last = state.isNew)) {
                        SectionHeader(
                            title = stringResource(R.string.gym_location),
                            subtitle = stringResource(R.string.gym_location_description)
                        )
                        LocationSection(
                            hasLocation = state.hasLocation,
                            isLocating = state.isLocating,
                            onSaveLocation = {
                                requestLocationPermission.launch(GymLocator.LOCATION_PERMISSIONS)
                            },
                            onPickOnMap = {
                                navigator.navigate(PickGymLocationDestination(state.latitude, state.longitude))
                            },
                            onClearLocation = { viewModel.onEvent(EditGymEvent.ClearLocation) }
                        )
                    }
                }
                if (!state.isNew) {
                    item {
                        SectionCard(shape = sectionShape(first = false, last = true)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    stringResource(R.string.delete_gym_description),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { deleteDialogOpen = true },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Icon(
                                        painterResource(sharedR.drawable.ic_delete),
                                        contentDescription = null,
                                        modifier = Modifier.size(ButtonDefaults.IconSize)
                                    )
                                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                                    Text(stringResource(R.string.delete_gym))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sectionShape(first: Boolean, last: Boolean): Shape {
    val small = CornerSize(4.dp)
    var shape = MaterialTheme.shapes.large
    if (!first) shape = shape.copy(topStart = small, topEnd = small)
    if (!last) shape = shape.copy(bottomStart = small, bottomEnd = small)
    return shape
}

@Composable
private fun SectionCard(shape: Shape, content: @Composable () -> Unit) {
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        content()
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        action?.invoke()
    }
}

@Composable
private fun IncrementRow(
    equipment: Equipment,
    value: String,
    unit: String,
    isLast: Boolean,
    onValueChange: (String) -> Unit,
) {
    val isValid = value.toValidIncrement() != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            getEquipmentIcon(equipment)?.let {
                Icon(
                    painterResource(it),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(24.dp)
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(equipment.equipmentNameResource),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            suffix = { Text(unit) },
            singleLine = true,
            isError = !isValid,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next
            ),
            shape = MaterialTheme.shapes.medium,
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.width(120.dp)
        )
    }
}

@Composable
private fun LocationSection(
    hasLocation: Boolean,
    isLocating: Boolean,
    onSaveLocation: () -> Unit,
    onPickOnMap: () -> Unit,
    onClearLocation: () -> Unit,
) {
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = if (hasLocation) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (hasLocation) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Icon(
                    painterResource(
                        if (hasLocation) sharedR.drawable.ic_location_on else sharedR.drawable.ic_location_off
                    ),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(24.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                stringResource(if (hasLocation) R.string.gym_location_saved else R.string.gym_location_not_saved),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onSaveLocation,
                enabled = !isLocating,
                shapes = ButtonDefaults.shapes()
            ) {
                if (isLocating) {
                    CircularProgressIndicator(
                        Modifier.size(ButtonDefaults.IconSize),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        painterResource(sharedR.drawable.ic_my_location),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                }
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(
                    stringResource(
                        if (hasLocation) R.string.update_gym_location else R.string.use_current_location
                    )
                )
            }
            OutlinedButton(
                onClick = onPickOnMap,
                enabled = !isLocating,
                shapes = ButtonDefaults.shapes()
            ) {
                Icon(
                    painterResource(sharedR.drawable.ic_map),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.pick_on_map))
            }
            if (hasLocation && !isLocating) {
                TextButton(onClick = onClearLocation) {
                    Text(stringResource(R.string.remove))
                }
            }
        }
    }
}

private val EditGymMessage.textRes: Int
    get() = when (this) {
        EditGymMessage.LOCATION_UNAVAILABLE -> R.string.location_unavailable
        EditGymMessage.LOCATION_UPDATED -> R.string.gym_location_updated
        EditGymMessage.LOCATION_PERMISSION_DENIED -> R.string.location_permission_denied
    }
