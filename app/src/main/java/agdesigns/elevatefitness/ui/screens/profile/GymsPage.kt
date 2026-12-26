package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.EditGymDestination
import agdesigns.elevatefitness.ui.navigation.GymsMapDestination
import androidx.annotation.DrawableRes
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

@Composable
internal fun GymsPage(state: ProfileState, navigator: DestinationsNavigator) {
    PageSection(description = stringResource(R.string.gyms_description)) {
        GroupedCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            state.gyms.forEach { gym ->
                subCard(onClick = { navigator.navigate(EditGymDestination(gymId = gym.gymId)) }) {
                    GymRow(
                        title = gym.name,
                        description = if (gym.hasLocation) stringResource(R.string.gym_has_location) else null,
                        icon = sharedR.drawable.ic_location_on,
                        trailingIcon = sharedR.drawable.ic_edit,
                        trailingDescription = stringResource(R.string.edit_gym)
                    )
                }
            }
            if (state.gyms.any { it.hasLocation }) {
                subCard(onClick = { navigator.navigate(GymsMapDestination) }) {
                    GymRow(
                        title = stringResource(R.string.gyms_map),
                        description = null,
                        icon = sharedR.drawable.ic_map,
                    )
                }
            }
            subCard(onClick = { navigator.navigate(EditGymDestination()) }) {
                GymRow(
                    title = stringResource(R.string.add_gym),
                    description = null,
                    icon = sharedR.drawable.ic_add,
                )
            }
        }
    }
}

@Composable
private fun GymRow(
    title: String,
    description: String?,
    @DrawableRes icon: Int,
    @DrawableRes trailingIcon: Int? = null,
    trailingDescription: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailingIcon != null) {
            Icon(painterResource(trailingIcon), contentDescription = trailingDescription)
        }
    }
}
