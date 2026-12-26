package agdesigns.elevatefitness.presentation.screens.workout.components

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.grpc.Workout
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import kotlin.math.sqrt
import agdesigns.elevatefitness.shared.R as sharedR

private val CARD_VERTICAL_PADDING = 6.dp
private val CARD_CORNER = 26.dp
private val SET_ROW_SPACING = 1.dp
private val PAGE_HORIZONTAL_PADDING = 22.dp
private val PAGE_VERTICAL_PADDING = 20.dp
// between the corners of the cards and the edge of a round screen
private val SCREEN_EDGE_MARGIN = 4.dp

/**
 * The latest executions of the current exercise (up to two, newest on the left), below the
 * workout page. The set to do next is highlighted in the newest one, to compare with it.
 */
@Composable
fun ExerciseHistoryPage(
    exercise: Workout.Exercise?,
    history: Workout.ExerciseHistory?,
    setsDone: Int,
    imperialSystem: Boolean,
    ambientMode: AmbientMode,
) {
    val executions = history?.executionsList.orEmpty().filter { it.repsCount > 0 }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = PAGE_HORIZONTAL_PADDING)
            .padding(top = PAGE_VERTICAL_PADDING, bottom = bottomPadding()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(sharedR.drawable.ic_history),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(R.string.exercise_history),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        // the sets below have no unit, it is said once here
        val unit = stringResource(if (imperialSystem) sharedR.string.lb else sharedR.string.kg)
        Text(
            listOfNotNull(exercise?.name, unit.takeIf { executions.isNotEmpty() }).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        if (executions.isEmpty()) {
            Text(
                stringResource(R.string.no_exercise_history),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            return@Column
        }
        // only the space left by the header: the cards show the sets that fit in it
        BoxWithConstraints(Modifier.weight(1f, fill = false)) {
            // the cards have the same rows and scroll together, to compare the same set in both
            val rows = visibleSets(executions.maxOf { it.repsCount }, maxHeight)
            // the set to do next is the first one shown, until the last sets are reached
            val newestSets = executions.first().repsCount
            val firstSet = if (setsDone < newestSets)
                setsDone.coerceAtMost((newestSets - rows).coerceAtLeast(0))
            else setsDone // more sets than last time: the older execution may still have them
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                executions.forEachIndexed { index, execution ->
                    ExecutionColumn(
                        execution = execution,
                        // the newest one is what the upcoming set is compared with
                        highlightedSet = if (index == 0) setsDone else null,
                        isDurationBased = exercise?.isDurationBased == true,
                        imperialSystem = imperialSystem,
                        ambientMode = ambientMode,
                        firstSet = firstSet,
                        visibleSets = rows,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** The lowest the cards can reach with their bottom corners still inside a round screen. */
@Composable
private fun bottomPadding(): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) return PAGE_VERTICAL_PADDING
    val radius = minOf(configuration.screenWidthDp, configuration.screenHeightDp) / 2f
    // a corner is inside the screen when the circle that rounds it is: this is how far the
    // center of that circle can be from the center of the screen, and its horizontal part
    val maxDistance = radius - SCREEN_EDGE_MARGIN.value - CARD_CORNER.value
    val horizontal = radius - PAGE_HORIZONTAL_PADDING.value - CARD_CORNER.value
    val vertical = sqrt((maxDistance * maxDistance - horizontal * horizontal).coerceAtLeast(0f))
    return (radius - vertical - CARD_CORNER.value).dp.coerceAtLeast(PAGE_VERTICAL_PADDING)
}

/** How many of the [sets] rows fit in a card of [availableHeight], leaving room for the hidden sets count. */
@Composable
private fun visibleSets(sets: Int, availableHeight: Dp): Int {
    val smallLine = lineHeight(MaterialTheme.typography.labelSmall)
    val setRow = lineHeight(MaterialTheme.typography.labelMedium) + SET_ROW_SPACING
    // the date is above the sets
    val setsHeight = availableHeight - CARD_VERTICAL_PADDING * 2 - smallLine
    if (setRow * sets <= setsHeight) return sets
    return ((setsHeight - smallLine) / setRow).toInt().coerceIn(1, sets)
}

/** Measured, as it depends on the font and on the font size chosen by the user. */
@Composable
private fun lineHeight(style: TextStyle): Dp {
    val height = rememberTextMeasurer().measure("0", style).size.height
    return with(LocalDensity.current) { height.toDp() }
}

@Composable
private fun ExecutionColumn(
    execution: Workout.PreviousPerformance,
    highlightedSet: Int?,
    isDurationBased: Boolean,
    imperialSystem: Boolean,
    ambientMode: AmbientMode,
    firstSet: Int,
    visibleSets: Int,
    modifier: Modifier = Modifier,
) {
    val interactive = ambientMode is AmbientMode.Interactive
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .background(
                if (interactive) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent,
                RoundedCornerShape(CARD_CORNER)
            )
            .padding(horizontal = 4.dp, vertical = CARD_VERTICAL_PADDING),
    ) {
        Text(
            if (execution.dateEpochMillis > 0L)
                DateUtils.getRelativeTimeSpanString(
                    execution.dateEpochMillis,
                    System.currentTimeMillis(),
                    DateUtils.DAY_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE
                ).toString()
            else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sets = execution.repsCount
        // an execution with fewer sets stops at its last ones
        val firstVisible = firstSet.coerceIn(0, (sets - visibleSets).coerceAtLeast(0))
        val lastVisible = minOf(sets, firstVisible + visibleSets)
        for (set in firstVisible until lastVisible) {
            val highlighted = set == highlightedSet
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SET_ROW_SPACING)
                    .background(
                        if (highlighted && interactive) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                        MaterialTheme.shapes.extraLarge
                    ),
            ) {
                Text(
                    formatSet(
                        reps = execution.getReps(set),
                        weight = execution.weightsList.getOrNull(set) ?: 0f,
                        isDurationBased = isDurationBased,
                        imperialSystem = imperialSystem,
                        showUnit = false,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (highlighted && interactive) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
        // one line for both directions, to leave more room for the sets
        val setsBelow = sets - lastVisible
        if (firstVisible > 0 || setsBelow > 0) {
            val description = listOfNotNull(
                pluralStringResource(R.plurals.sets_above, firstVisible, firstVisible)
                    .takeIf { firstVisible > 0 },
                pluralStringResource(R.plurals.sets_below, setsBelow, setsBelow)
                    .takeIf { setsBelow > 0 },
            ).joinToString()
            Text(
                listOfNotNull(
                    "↑ $firstVisible".takeIf { firstVisible > 0 },
                    "↓ $setsBelow".takeIf { setsBelow > 0 },
                ).joinToString("   "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}
