package agdesigns.elevatefitness.ui.common

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel

/**
 * Warns that the AI coach works best in English, in the card of its setting: it expands when the
 * user tries to turn the coach on in another language, which only [onConfirm] does.
 */
@Composable
fun OnDeviceAiLanguageCard(visible: Boolean, onConfirm: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible,
        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
            expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
        exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()) +
            shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ),
            shape = MaterialTheme.shapes.medium,
            // read by TalkBack when it appears, the switch does not turn on
            modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(sharedR.drawable.ic_warning),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.on_device_ai_language_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.on_device_ai_language_info),
                    style = MaterialTheme.typography.bodySmall
                )
                TextButton(
                    onClick = onConfirm,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.on_device_ai_language_turn_on))
                }
            }
        }
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class)
class OnDeviceAiLanguageViewModel(
    private val onDeviceAi: OnDeviceAiRepository
) : ViewModel() {
    val warningNeeded: StateFlow<Boolean> = onDeviceAi.languageWarningNeeded
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    fun refresh() {
        viewModelScope.launch {
            // also when the coach is off: the profile warns before turning it on
            onDeviceAi.refreshLanguage()
            // there is nothing to warn about where the coach can't be used
            if (onDeviceAi.enabled.first()) onDeviceAi.refreshStatus()
        }
    }

    fun keepOn() {
        viewModelScope.launch { onDeviceAi.acceptLanguage() }
    }

    fun turnOff() {
        viewModelScope.launch { onDeviceAi.disable() }
    }
}

/**
 * Dialog with the same warning when the language of the app changed after the AI coach was turned on, wherever it was
 * changed (the profile or the settings of the phone): the coach is paused until the user chooses.
 */
@Composable
fun OnDeviceAiLanguageCheck(viewModel: OnDeviceAiLanguageViewModel = metroViewModel()) {
    val warningNeeded by viewModel.warningNeeded.collectAsState()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    if (warningNeeded) {
        AlertDialog(
            // it has to be answered
            onDismissRequest = {},
            icon = { Icon(painterResource(sharedR.drawable.ic_warning), contentDescription = null) },
            title = { Text(stringResource(R.string.on_device_ai_language_changed_title)) },
            text = { Text(stringResource(R.string.on_device_ai_language_changed_info)) },
            confirmButton = {
                TextButton(onClick = viewModel::keepOn) {
                    Text(stringResource(R.string.on_device_ai_language_keep_on))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::turnOff) { Text(stringResource(R.string.on_device_ai_language_turn_off)) }
            }
        )
    }
}
