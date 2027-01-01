package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Why the gym of a new workout was picked, shown in [GymSelectionCard]. */
enum class GymSelectionReason {
    // no gym could be picked
    NONE,
    // same gym as the last workout
    LAST_WORKOUT,
    // the user is at (close to) the gym's saved location
    NEARBY,
}

/** Shows the gym of the workout, tapping it opens the gym picker. */
@Composable
fun GymChip(
    gymName: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                gymName ?: stringResource(R.string.no_gym),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                painterResource(if (gymName != null) sharedR.drawable.ic_location_on else sharedR.drawable.ic_location_off),
                contentDescription = stringResource(R.string.select_gym),
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            Icon(
                painterResource(sharedR.drawable.ic_edit),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        },
        modifier = modifier
    )
}

/**
 * Tells which gym was selected automatically for a new workout (or that none was), and offers to
 * change it. Looks like the other suggestion cards of the workout.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GymSelectionCard(
    visible: Boolean,
    gymName: String?,
    reason: GymSelectionReason,
    onChange: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible,
        enter = slideInVertically(MaterialTheme.motionScheme.slowSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.slowEffectsSpec()),
        exit = slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
    ) {
        Card(modifier = modifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(if (gymName != null) sharedR.drawable.ic_location_on else sharedR.drawable.ic_location_off),
                    contentDescription = null,
                    modifier = Modifier.padding(start = 16.dp)
                )
                Text(
                    text = if (gymName != null) stringResource(R.string.training_at_gym, gymName)
                    else stringResource(R.string.which_gym_question),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 16.dp)
                        .weight(1f)
                )
                LabelTooltip(stringResource(R.string.close_icon)) {
                    IconButton(
                        onClick = onDismiss,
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
                text = stringResource(
                    when {
                        gymName == null -> R.string.gym_selection_none
                        reason == GymSelectionReason.NEARBY -> R.string.gym_selection_nearby
                        else -> R.string.gym_selection_last_workout
                    }
                ),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.End
            ) {
                if (gymName != null) {
                    TextButton(onClick = onChange) {
                        Text(stringResource(R.string.change_gym))
                    }
                    Button(onClick = onDismiss) {
                        Text(stringResource(R.string.info_dialog_confirm))
                    }
                } else {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.modification_suggestion_not_this_time))
                    }
                    Button(onClick = onChange) {
                        Text(stringResource(R.string.choose_gym))
                    }
                }
            }
        }
    }
}

/**
 * Picks the gym of a workout. Gyms can also be edited from here (e.g., to fix their increments),
 * and new ones added: both open the full screen gym editor through [onEditGym] / [onAddGym].
 */
@Composable
fun GymPickerDialog(
    dialogIsOpen: Boolean,
    gyms: List<Gym>,
    selectedGymId: Long?,
    onSelect: (Long?) -> Unit,
    onAddGym: () -> Unit,
    onEditGym: (Gym) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!dialogIsOpen) return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(sharedR.drawable.ic_location_on), contentDescription = null) },
        title = { Text(stringResource(R.string.select_gym)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.select_gym_description),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                // one rounded group, like GroupedCard: 2dp gaps and small inner corners
                val items = gyms.size + 2
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.selectableGroup()
                ) {
                    gyms.forEachIndexed { index, gym ->
                        GymOption(
                            label = gym.name,
                            description = if (gym.hasLocation) stringResource(R.string.gym_has_location) else null,
                            selected = gym.gymId == selectedGymId,
                            shape = groupShape(index, items),
                            onClick = { onSelect(gym.gymId) },
                            onEdit = { onEditGym(gym) }
                        )
                    }
                    GymOption(
                        label = stringResource(R.string.no_gym),
                        description = stringResource(R.string.no_gym_description),
                        selected = selectedGymId == null,
                        shape = groupShape(gyms.size, items),
                        onClick = { onSelect(null) },
                        onEdit = null
                    )
                    Surface(
                        shape = groupShape(items - 1, items),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onAddGym)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                painterResource(sharedR.drawable.ic_add),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                stringResource(R.string.new_gym),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.gym_dialog_close))
            }
        }
    )
}

@Composable
private fun groupShape(index: Int, count: Int): Shape {
    val small = CornerSize(4.dp)
    var shape = MaterialTheme.shapes.large
    if (index > 0) shape = shape.copy(topStart = small, topEnd = small)
    if (index < count - 1) shape = shape.copy(bottomStart = small, bottomEnd = small)
    return shape
}

@Composable
private fun GymOption(
    label: String,
    description: String?,
    selected: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
) {
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(start = 4.dp, end = 4.dp)
        ) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp)
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (description != null) {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onEdit != null) {
                LabelTooltip(stringResource(R.string.edit_gym_named, label)) {
                    IconButton(onClick = onEdit) {
                        Icon(
                            painterResource(sharedR.drawable.ic_edit),
                            contentDescription = stringResource(R.string.edit_gym_named, label)
                        )
                    }
                }
            }
        }
    }
}

/** Small "pill" telling the gym of a historic record, highlighted if it is the current gym. */
@Composable
fun GymBadge(
    gymName: String?,
    isCurrentGym: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = if (isCurrentGym) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (isCurrentGym) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 2.dp, bottom = 2.dp)
        ) {
            Icon(
                painterResource(if (gymName != null) sharedR.drawable.ic_location_on else sharedR.drawable.ic_location_off),
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                when {
                    isCurrentGym -> stringResource(R.string.this_gym, gymName.orEmpty())
                    gymName != null -> gymName
                    else -> stringResource(R.string.no_gym)
                },
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
