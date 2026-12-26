package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.formatWeight
import agdesigns.elevatefitness.utils.Milestone
import agdesigns.elevatefitness.utils.MilestoneTrack
import agdesigns.elevatefitness.utils.Milestones
import android.icu.text.CompactDecimalFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
internal fun MilestonesPage(state: ProfileState) {
    val milestones = state.milestones ?: return
    TrackSection(
        title = stringResource(R.string.milestones_workouts),
        icon = sharedR.drawable.ic_workspace_premium,
        track = milestones.workouts,
        remaining = workoutsToGo(milestones.workouts),
        format = { workoutsText(it.toInt()) }
    )
    TrackSection(
        title = stringResource(R.string.milestones_volume),
        icon = sharedR.drawable.ic_weight,
        track = milestones.volume,
        remaining = stringResource(
            R.string.milestone_volume_to_go,
            wholeWeight(milestones.volume.next - milestones.volume.current, state.imperialSystem),
            wholeWeight(milestones.volume.next, state.imperialSystem)
        ),
        format = { wholeWeight(it, state.imperialSystem) }
    )
    milestones.biggestWorkout?.let {
        PageSection(title = stringResource(R.string.milestones_biggest_workout)) {
            GroupedCard(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                subCard {
                    MilestoneRow(sharedR.drawable.ic_trophy, wholeWeight(it.value, state.imperialSystem), it)
                }
            }
        }
    }
}

@Composable
private fun wholeWeight(kg: Double, imperialSystem: Boolean) =
    formatWeight(kg, imperialSystem, fractionDigits = 0)

@Composable
private fun workoutsText(count: Int) = pluralStringResource(R.plurals.workout_count, count, count)

@Composable
private fun workoutsToGo(track: MilestoneTrack): String {
    val remaining = (track.next - track.current).toInt()
    return pluralStringResource(R.plurals.milestone_workouts_to_go, remaining, remaining, track.next.toInt())
}

@Composable
private fun TrackSection(
    title: String,
    @DrawableRes icon: Int,
    track: MilestoneTrack,
    remaining: String,
    format: @Composable (Double) -> String
) {
    PageSection(title = title) {
        GroupedCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            subCard {
                Text(format(track.current), style = MaterialTheme.typography.headlineSmall)
                NextMilestone(track, remaining, Modifier.padding(top = 8.dp))
            }
            track.reached.asReversed().forEach { milestone ->
                subCard { MilestoneRow(icon, format(milestone.value), milestone) }
            }
        }
    }
}

@Composable
private fun NextMilestone(track: MilestoneTrack, remaining: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        LinearProgressIndicator(progress = { track.progress }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(
            remaining,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MilestoneRow(@DrawableRes icon: Int, value: String, milestone: Milestone) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(value, style = MaterialTheme.typography.bodyLarge)
            Text(
                milestone.reachedOn.localized(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Totals and the next milestone, for the list of the tab */
@Composable
internal fun MilestonesCard(
    milestones: Milestones,
    imperialSystem: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.milestones_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    painterResource(sharedR.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 16.dp)
            ) {
                Badge(
                    icon = sharedR.drawable.ic_workspace_premium,
                    value = compactNumber(milestones.workouts.current),
                    label = stringResource(R.string.milestones_workouts),
                    modifier = Modifier.weight(1f)
                )
                Badge(
                    icon = sharedR.drawable.ic_weight,
                    value = compactWeight(milestones.volume.current, imperialSystem),
                    label = stringResource(R.string.milestones_volume),
                    modifier = Modifier.weight(1f)
                )
                milestones.biggestWorkout?.let {
                    Badge(
                        icon = sharedR.drawable.ic_trophy,
                        value = compactWeight(it.value, imperialSystem),
                        label = stringResource(R.string.milestones_biggest_workout),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            NextMilestone(milestones.workouts, workoutsToGo(milestones.workouts))
        }
    }
}

@Composable
private fun Badge(@DrawableRes icon: Int, value: String, label: String, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** E.g., "310K": three totals have to fit next to each other */
@Composable
private fun compactNumber(value: Double): String {
    val locale = Locale.getDefault()
    val format = remember(locale) {
        CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
    }
    return format.format(value)
}

@Composable
private fun compactWeight(kg: Double, imperialSystem: Boolean): String =
    compactNumber(maybeKgToLb(kg, imperialSystem)) + " " +
            stringResource(if (imperialSystem) R.string.lb else R.string.kg)
