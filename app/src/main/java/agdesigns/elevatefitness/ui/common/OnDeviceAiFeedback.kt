package agdesigns.elevatefitness.ui.common

import androidx.compose.ui.res.painterResource
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.AI_PERSONALITY_MAX
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** What the user can say was wrong with a text written by the on-device model. */
private enum class AiFeedbackProblem(val labelRes: Int) {
    INACCURATE(R.string.ai_feedback_inaccurate),
    NOT_HELPFUL(R.string.ai_feedback_not_helpful),
    PERSONALITY(R.string.ai_feedback_personality),
    NOT_WORKING(R.string.ai_feedback_not_working)
}

/**
 * Bottom of a card with a text written by Gemini Nano: the disclaimer, a button to write it again
 * and a dislike button. Disliking shows chips with the likely problems, each one with a way to
 * fix it: regenerating, changing the personality of the coach or turning the feature off.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OnDeviceAiFeedback(
    personality: Int,
    onRegenerate: () -> Unit,
    onPersonalityChange: (Int) -> Unit,
    onDisable: () -> Unit,
    modifier: Modifier = Modifier
) {
    var disliked by rememberSaveable { mutableStateOf(false) }
    var problem by rememberSaveable { mutableStateOf<AiFeedbackProblem?>(null) }
    val regenerate = {
        disliked = false
        problem = null
        onRegenerate()
    }
    val mutedColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.plan_ai_summary_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor,
                modifier = Modifier.weight(1f)
            )
            LabelTooltip(stringResource(R.string.ai_feedback_regenerate)) {
                IconButton(onClick = regenerate) {
                    Icon(
                        painterResource(sharedR.drawable.ic_refresh),
                        contentDescription = stringResource(R.string.ai_feedback_regenerate)
                    )
                }
            }
            LabelTooltip(stringResource(R.string.ai_feedback_dislike)) {
                IconToggleButton(
                    checked = disliked,
                    onCheckedChange = {
                        disliked = it
                        if (!it) problem = null
                    }
                ) {
                    Icon(
                        painterResource(if (disliked) sharedR.drawable.ic_thumb_down_filled else sharedR.drawable.ic_thumb_down),
                        contentDescription = stringResource(R.string.ai_feedback_dislike)
                    )
                }
            }
        }
        AnimatedVisibility(
            disliked,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
        ) {
            Column(Modifier.padding(top = 4.dp)) {
                Text(
                    stringResource(R.string.ai_feedback_what_went_wrong),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiFeedbackProblem.entries.forEach { entry ->
                        FilterChip(
                            selected = problem == entry,
                            onClick = { problem = if (problem == entry) null else entry },
                            label = { Text(stringResource(entry.labelRes)) }
                        )
                    }
                }
                val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    problem,
                    transitionSpec = { fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec) },
                    label = "ai_feedback_problem"
                ) { selected ->
                    if (selected != null) {
                        AiFeedbackSuggestion(
                            problem = selected,
                            personality = personality,
                            onRegenerate = regenerate,
                            onPersonalityChange = onPersonalityChange,
                            onDisable = onDisable
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiFeedbackSuggestion(
    problem: AiFeedbackProblem,
    personality: Int,
    onRegenerate: () -> Unit,
    onPersonalityChange: (Int) -> Unit,
    onDisable: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(
                    when (problem) {
                        AiFeedbackProblem.INACCURATE -> R.string.ai_feedback_inaccurate_info
                        AiFeedbackProblem.NOT_HELPFUL -> R.string.ai_feedback_not_helpful_info
                        AiFeedbackProblem.PERSONALITY -> R.string.ai_feedback_personality_info
                        AiFeedbackProblem.NOT_WORKING -> R.string.ai_feedback_not_working_info
                    }
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            if (problem == AiFeedbackProblem.PERSONALITY) {
                OnDeviceAiPersonalitySlider(
                    personality = personality,
                    onPersonalityChange = onPersonalityChange,
                    showInfo = false,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            if (problem == AiFeedbackProblem.NOT_WORKING) {
                Button(
                    onClick = onDisable,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.ai_feedback_turn_off))
                }
            } else {
                FilledTonalButton(
                    onClick = onRegenerate,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(
                        painterResource(sharedR.drawable.ic_refresh),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.ai_feedback_regenerate))
                }
            }
        }
    }
}

/** Slider choosing the tone of the AI coach, from very encouraging to very critical. */
@Composable
fun OnDeviceAiPersonalitySlider(
    personality: Int,
    onPersonalityChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showInfo: Boolean = true,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    // local value so dragging is smooth, saved once the user lets go
    var sliderValue by remember(personality) { mutableFloatStateOf(personality.toFloat()) }
    val shownLevel = sliderValue.roundToInt()
    // the info is only useful after changing it
    var changed by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Text(
            stringResource(
                R.string.on_device_ai_personality,
                stringResource(
                    when (shownLevel) {
                        0 -> R.string.on_device_ai_personality_very_encouraging
                        1 -> R.string.on_device_ai_personality_encouraging
                        3 -> R.string.on_device_ai_personality_critical
                        4 -> R.string.on_device_ai_personality_very_critical
                        else -> R.string.on_device_ai_personality_balanced
                    }
                )
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = labelColor
        )
        Slider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = {
                if (sliderValue.roundToInt() != personality) {
                    changed = true
                    onPersonalityChange(sliderValue.roundToInt())
                }
            },
            valueRange = 0f..AI_PERSONALITY_MAX.toFloat(),
            steps = AI_PERSONALITY_MAX - 1,
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.on_device_ai_personality_positive_end),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                modifier = Modifier.weight(1f)
            )
            Text(
                stringResource(R.string.on_device_ai_personality_critical_end),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor
            )
        }
        AnimatedVisibility(
            showInfo && changed,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
        ) {
            Text(
                stringResource(R.string.on_device_ai_personality_info),
                style = MaterialTheme.typography.bodySmall,
                color = labelColor,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
