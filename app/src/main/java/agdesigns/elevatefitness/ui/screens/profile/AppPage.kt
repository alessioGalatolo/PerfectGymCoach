package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.utils.displayRes
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Theme
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.ConnectedToggleButtonGroup
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.utils.getLangPreferenceDropdownEntries
import agdesigns.elevatefitness.utils.plus
import android.os.Build
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AppPage(
    profileState: ProfileState,
    viewModel: ProfileViewModel,
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // get locales from .xml config and add system default
    val locales = context.getLangPreferenceDropdownEntries().plus(
        Pair(
            "und",
            stringResource(R.string.system_default)
    ))
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        GroupedCard(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
        ) {
            subCard(
                onClick = {
                    viewModel.onEvent(ProfileEvent.SwitchImperialSystem(
                        !profileState.imperialSystem
                    ))
                }
            ) {
                // Imperial System Switch
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.use_imperial_system),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = profileState.imperialSystem,
                        onCheckedChange = { viewModel.onEvent(ProfileEvent.SwitchImperialSystem(it)) }
                    )
                }
            }
            subCard {
                // Theme selection. The buttons go below the label and take the whole width, so
                // "Same as system" fits also with large font sizes and narrow screens
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.theme),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    ConnectedToggleButtonGroup(
                        options = Theme.entries,
                        selected = profileState.theme,
                        onSelect = { viewModel.onEvent(ProfileEvent.UpdateTheme(it)) },
                        label = { stringResource(it.displayRes) },
                        maxLines = 2,
                        edgeAlignedText = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            subCard(
                onClick = { expanded = !expanded }
            ) {
                // select language
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        // LocaleManager is only available for tiramisu+
                        // compat version does not work very well with compose
                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = it }) {
                            OutlinedTextField(
                                value = locales[profileState.language]
                                    ?: stringResource(R.string.system_default),
                                onValueChange = { },
                                readOnly = true,
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(
                                        expanded = expanded
                                    )
                                },
                                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                                modifier = Modifier.menuAnchor(
                                    ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                                    true
                                )
                            )
                            DropdownMenuPopup(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                modifier = Modifier.exposedDropdownSize()
                            ) {
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(0, 1),
                                    interactionSource = remember { MutableInteractionSource() },
                                ) {
                                    locales.entries.forEachIndexed { menuIndex, locale ->
                                        SelectableDropdownMenuItem(
                                            text = {
                                                Text(
                                                    locale.value,
                                                    style = MaterialTheme.typography.bodyLarge
                                                )
                                            },
                                            onClick = {
                                                expanded = false
                                                if (locale.key != "und") {
                                                    viewModel.onEvent(
                                                        ProfileEvent.ChangeLanguage(
                                                            locale.key
                                                        )
                                                    )
                                                } else {
                                                    viewModel.onEvent(
                                                        ProfileEvent.ChangeLanguage(
                                                            null
                                                        )
                                                    )
                                                }
                                            },
                                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                                            trailingContent = if (
                                                    locale.key == profileState.language || (locale.key == "und" && profileState.language == null)
                                                ) {
                                                {
                                                    Icon(
                                                        painterResource(sharedR.drawable.ic_check_circle_filled),
                                                        null
                                                    )
                                                }
                                            } else null,
                                            selected = locale.key == profileState.language || (locale.key == "und" && profileState.language == null),
                                            shapes = MenuDefaults.itemShape(menuIndex, locales.size),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            stringResource(R.string.inapp_language_selector_not_supported),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            subCard(
                onClick = {
                    viewModel.onEvent(ProfileEvent.ToggleLockHorizontalScroll(
                        !profileState.lockHorizontalScroll
                    ))
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.lock_workout_scroll),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = profileState.lockHorizontalScroll,
                        onCheckedChange = {
                            viewModel.onEvent(
                                ProfileEvent.ToggleLockHorizontalScroll(
                                    it
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}
