package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.screens.history.History
import agdesigns.elevatefitness.ui.screens.home.Home
import agdesigns.elevatefitness.ui.screens.profile.Profile
import agdesigns.elevatefitness.ui.screens.statistics.Statistics
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlinx.coroutines.flow.MutableSharedFlow

sealed interface BottomBarDestination: TopLevelRoute {
    val label: Int
    val icon: ImageVector
    val iconSelected: ImageVector
}


data object HomeDestination: BottomBarDestination {
    override val label = R.string.home
    override val icon = Icons.Outlined.Home
    override val iconSelected = Icons.Filled.Home
}

data object HistoryDestination: BottomBarDestination {
    override val label = R.string.history
    override val icon = Icons.Outlined.History
    override val iconSelected = Icons.Filled.History
}

data object StatisticsDestination: BottomBarDestination {
    override val label = R.string.statistics
    override val icon = Icons.Outlined.Analytics
    override val iconSelected = Icons.Filled.Analytics
}

data object ProfileDestination: BottomBarDestination {
    override val label = R.string.profile
    override val icon = Icons.Outlined.Person
    override val iconSelected = Icons.Filled.Person
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
context(sharedTransitionScope: SharedTransitionScope)
fun EntryProviderScope< Any>.bottomBarEntryBuilder(
    destinationsNavigator: DestinationsNavigator,
    setPrimaryAction: (origin: Route, PrimaryActionContent) -> Unit,
    refreshContentFlow: MutableSharedFlow<Any>,
    fabOverlapHeight: () -> Dp,
) {
    with (sharedTransitionScope) {
        entry<HomeDestination>(metadata = FadeThroughTransition) {
            Home(
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
                navigator = destinationsNavigator,
                changePrimaryActionContent = { newFab ->
                    setPrimaryAction(it, newFab)
                },
                refreshContentRequest = refreshContentFlow,
                fabHeight = fabOverlapHeight,
            )
        }
        entry<HistoryDestination>(
            metadata = FadeThroughTransition + ListDetailSceneStrategy.listPane(
                sceneKey = HistoryDetailSceneKey,
                detailPlaceholder = {
                    EmptyScreenInfo(
                        Icons.Default.History,
                        R.string.no_workout_selected,
                        titleRes = R.string.no_workout_selected,
                        subtitleRes = R.string.no_workout_selected_info
                    )
                }
                // Not a detail pane, but makes History render with the placeholder on the right
                // on wide layouts instead of a stretched list
            ) + mapOf(DETAIL_PANE_METADATA_KEY to true)
        ) {
            History(
                navigator = destinationsNavigator,
                refreshContentRequest = refreshContentFlow
            )
        }
        // Only split when an exercise is opened: alone, Statistics uses the whole width
        entry<StatisticsDestination>(
            metadata = FadeThroughTransition + ListDetailSceneStrategy.listPane(sceneKey = StatisticsDetailSceneKey)
        ) {
            Statistics(
                navigator = destinationsNavigator,
                refreshContentRequest = refreshContentFlow
            )
        }
        entry<ProfileDestination>(metadata = FadeThroughTransition) {
            Profile(
                navigator = destinationsNavigator,
                refreshContentRequest = refreshContentFlow
            )
        }
    }
}

val BOTTOM_BAR_ROUTES : List<BottomBarDestination> = listOf(
    HomeDestination,
    HistoryDestination,
    StatisticsDestination,
    ProfileDestination
)