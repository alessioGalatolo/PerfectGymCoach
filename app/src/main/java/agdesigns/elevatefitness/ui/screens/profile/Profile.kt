package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.OnDeviceAiStatus
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.shared.maybeKgToLb
import agdesigns.elevatefitness.shared.maybeLbToKg
import agdesigns.elevatefitness.ui.common.GroupedCard
import agdesigns.elevatefitness.ui.common.readableContentWidth
import agdesigns.elevatefitness.ui.navigation.DestinationsNavigator
import agdesigns.elevatefitness.ui.navigation.ProfileDestination
import agdesigns.elevatefitness.ui.navigation.ProfilePageDestination
import agdesigns.elevatefitness.utils.bodyWeightTrend
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharedFlow

/**
 * The view model of the "You" tab and its pages. It belongs to the activity: exports and restores
 * go on when a page is closed, and a page can be opened again without the tab.
 */
@Composable
internal fun sharedProfileViewModel(): ProfileViewModel =
    hiltViewModel(viewModelStoreOwner = LocalActivity.current as ComponentActivity)

/** The "You" tab: a summary of the user and the list of the pages with everything else */
@Composable
fun Profile(
    navigator: DestinationsNavigator,
    refreshContentRequest: SharedFlow<Any>,
    viewModel: ProfileViewModel = sharedProfileViewModel()
) {
    val state by viewModel.state.collectAsState()
    val scrollState = rememberScrollState()
    // the view model is kept: these may have changed since the tab was last opened
    LaunchedEffect(viewModel) { viewModel.onEvent(ProfileEvent.RefreshDevices) }
    LifecycleResumeEffect(viewModel) {
        viewModel.onEvent(ProfileEvent.RefreshHealthConnectStatus())
        onPauseOrDispose {}
    }
    LaunchedEffect(refreshContentRequest) {
        refreshContentRequest.collect {
            if (it == ProfileDestination) {
                // this refresh is for us
                scrollState.animateScrollTo(0)
            }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    // an open page shows them itself, also when it is next to this list
    if (navigator.visibleBackStack.none { it is ProfilePageDestination }) {
        ProfileOutcomes(state, viewModel, snackbarHostState)
    }
    val openPage = { page: ProfilePage ->
        navigator.navigate(ProfilePageDestination(page))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(innerPadding)
                .readableContentWidth()
                .padding(16.dp)
        ) {
            ProfileHeader(
                state = state,
                onWeightChange = { viewModel.onEvent(ProfileEvent.UpdateWeight(it)) },
                onClick = { openPage(ProfilePage.PERSONAL_DETAILS) },
                onWeightHistoryClick = { openPage(ProfilePage.WEIGHT) }
            )
            state.milestones?.let {
                MilestonesCard(it, state.imperialSystem, onClick = { openPage(ProfilePage.MILESTONES) })
            }
            PagesCard(
                pages = listOf(
                    ProfilePage.TRAINING to stringResource(R.string.training_summary),
                    ProfilePage.GYMS to if (state.gyms.isEmpty())
                        stringResource(R.string.gyms_summary_empty)
                    else
                        pluralStringResource(R.plurals.gyms_summary, state.gyms.size, state.gyms.size),
                    ProfilePage.AI_COACH to aiCoachSummary(state),
                    ProfilePage.WATCH to stringResource(
                        if (state.hasConnectedWatch) R.string.watch_connected
                        else R.string.no_wearable_connected
                    )
                ),
                onOpen = openPage
            )
            PagesCard(
                pages = listOf(
                    ProfilePage.APP to stringResource(R.string.app_settings_summary),
                    ProfilePage.DATA_PRIVACY to dataPrivacySummary(state),
                    ProfilePage.ABOUT to stringResource(R.string.about_summary)
                ),
                onOpen = openPage,
                highlighted = ProfilePage.DATA_PRIVACY.takeIf {
                    state.isBackupDue || state.autoBackup?.needsAttention == true
                }
            )
        }
    }
}

@Composable
private fun aiCoachSummary(state: ProfileState): String = stringResource(
    when {
        state.onDeviceAiStatus == OnDeviceAiStatus.UNAVAILABLE ||
                state.onDeviceAiStatus == OnDeviceAiStatus.UNSUPPORTED_VERSION ->
            R.string.ai_coach_summary_unavailable
        !state.onDeviceAi -> R.string.summary_off
        state.onDeviceAiStatus == OnDeviceAiStatus.DOWNLOADING -> R.string.on_device_ai_downloading
        state.onDeviceAiStatus == OnDeviceAiStatus.DOWNLOADABLE -> R.string.on_device_ai_needs_download
        else -> R.string.summary_on
    }
)

@Composable
private fun dataPrivacySummary(state: ProfileState): String = stringResource(
    when {
        state.autoBackup?.needsAttention == true -> R.string.data_privacy_summary_auto_backup_failed
        state.isBackupDue -> R.string.data_privacy_summary_backup_due
        !state.healthConnect.isAvailable -> R.string.data_privacy_summary
        state.healthConnect.isConnected -> R.string.data_privacy_summary_connected
        else -> R.string.data_privacy_summary_not_connected
    }
)

/** Name, age and measurements at a glance. The weight changes often, so it is edited here */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileHeader(
    state: ProfileState,
    onWeightChange: (Float) -> Unit,
    onClick: () -> Unit,
    onWeightHistoryClick: () -> Unit
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (state.name.isNotBlank())
                            stringResource(R.string.salute_user, state.name)
                        else
                            stringResource(R.string.what_is_your_name),
                        style = MaterialTheme.typography.headlineSmallEmphasized
                    )
                    Text(
                        text = profileSummary(state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.milestones?.let {
                        Text(
                            text = stringResource(R.string.training_since, monthAndYear(it.firstWorkout)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    painterResource(sharedR.drawable.ic_chevron_right),
                    contentDescription = null,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
            MeasurementRow(
                label = stringResource(R.string.weight),
                value = maybeKgToLb(state.weight, state.imperialSystem),
                unit = if (state.imperialSystem) stringResource(R.string.lb) else stringResource(R.string.kg),
                onValueChange = { onWeightChange(maybeLbToKg(it, state.imperialSystem)) },
                keyboardController = LocalSoftwareKeyboardController.current,
                focusManager = LocalFocusManager.current
            )
            if (state.weightHistory.isNotEmpty()) {
                WeightTrendRow(state, onWeightHistoryClick)
            }
        }
    }
}

@Composable
private fun WeightTrendRow(state: ProfileState, onClick: () -> Unit) {
    val trend = remember(state.weightHistory) { bodyWeightTrend(state.weightHistory) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(
                onClickLabel = stringResource(R.string.weight_history_title),
                role = Role.Button,
                onClick = onClick
            )
            .heightIn(min = 48.dp)
    ) {
        if (trend != null) {
            WeightSparkline(trend.points, Modifier.size(width = 72.dp, height = 32.dp))
            Spacer(Modifier.width(16.dp))
        }
        Text(
            if (trend != null) weightTrendText(trend, state.imperialSystem)
            else stringResource(R.string.weight_history_title),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painterResource(sharedR.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
}

private fun monthAndYear(date: LocalDate): String {
    val locale = Locale.getDefault()
    return date.format(
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale)
    )
}

@Composable
private fun profileSummary(state: ProfileState): String {
    val age = ChronoUnit.YEARS.between(state.userBirthday, ZonedDateTime.now()).toInt()
    val ageText = pluralStringResource(R.plurals.i_years, age, age)
    if (state.height <= 0f) return ageText
    val inches = state.height / 2.54f
    val height = if (state.imperialSystem)
        stringResource(
            R.string.feet_inches_value,
            (inches / 12).toInt().toString(),
            (inches % 12).toInt().toString()
        )
    else
        "${state.height.roundToInt()} cm"
    return stringResource(
        R.string.profile_summary,
        ageText,
        height,
        ((state.bmi * 10).roundToInt() / 10.0).toString()
    )
}

@Composable
private fun PagesCard(
    pages: List<Pair<ProfilePage, String>>,
    onOpen: (ProfilePage) -> Unit,
    highlighted: ProfilePage? = null
) {
    GroupedCard(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        pages.forEach { (page, summary) ->
            subCard(onClick = { onOpen(page) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(painterResource(page.icon), contentDescription = null)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(page.title), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (page == highlighted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        painterResource(sharedR.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
