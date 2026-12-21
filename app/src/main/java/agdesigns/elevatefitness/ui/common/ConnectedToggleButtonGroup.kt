package agdesigns.elevatefitness.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * Material 3 expressive connected button group for a single choice among [options] (the pattern of
 * the official `SingleSelectConnectedButtonGroupSample`: material3 has no dedicated component for
 * it, `ButtonGroup` is meant for standard, non-connected groups).
 *
 * The selected button is wider than the others by [ButtonGroupDefaults.ExpandedRatio].
 *
 * @param tonal use [FilledTonalToggleButton] instead of [ToggleButton].
 * @param maxLines max lines of each label.
 * @param edgeAlignedText align the labels of the unselected outer buttons towards the outside, so
 *   long labels have more room when they get compressed by the selected one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ConnectedToggleButtonGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
    colors: ToggleButtonColors =
        if (tonal) FilledTonalToggleButtonDefaults.colors() else ToggleButtonDefaults.colors(),
    maxLines: Int = 1,
    edgeAlignedText: Boolean = false,
) {
    Row(
        // all buttons as tall as the tallest one (a label wrapping on two lines)
        modifier = modifier.height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selected
            val buttonModifier = Modifier
                .weight(if (checked) 1f + ButtonGroupDefaults.ExpandedRatio else 1f)
                .fillMaxHeight()
                .semantics { role = Role.RadioButton }
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val textAlign = when {
                !edgeAlignedText || checked -> TextAlign.Center
                index == 0 -> TextAlign.End
                index == options.lastIndex -> TextAlign.Start
                else -> TextAlign.Center
            }
            val content: @Composable () -> Unit = {
                Text(
                    label(option),
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = textAlign,
                )
            }
            if (tonal) {
                FilledTonalToggleButton(
                    checked = checked,
                    onCheckedChange = { onSelect(option) },
                    modifier = buttonModifier,
                    shapes = shapes,
                    colors = colors,
                ) { content() }
            } else {
                ToggleButton(
                    checked = checked,
                    onCheckedChange = { onSelect(option) },
                    modifier = buttonModifier,
                    shapes = shapes,
                    colors = colors,
                ) { content() }
            }
        }
    }
}
