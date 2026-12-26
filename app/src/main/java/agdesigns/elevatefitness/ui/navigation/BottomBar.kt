package agdesigns.elevatefitness.ui.navigation

import androidx.annotation.DrawableRes
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.ui.common.EmptyScreenInfo
import agdesigns.elevatefitness.ui.screens.history.History
import agdesigns.elevatefitness.ui.screens.home.Home
import agdesigns.elevatefitness.ui.screens.profile.Profile
import agdesigns.elevatefitness.ui.screens.statistics.Statistics
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.serialization.Serializable

@Serializable
sealed interface BottomBarDestination: TopLevelRoute, SavedRoute {
    val label: Int
    @get:DrawableRes val icon: Int
    @get:DrawableRes val iconSelected: Int
}


@Serializable
data object HomeDestination: BottomBarDestination {
    override val label = R.string.home
    override val icon = sharedR.drawable.ic_home
    override val iconSelected = sharedR.drawable.ic_home_filled
}

@Serializable
data object HistoryDestination: BottomBarDestination {
    override val label = R.string.history
    override val icon = sharedR.drawable.ic_history
    override val iconSelected = sharedR.drawable.ic_history_filled
}

@Serializable
data object StatisticsDestination: BottomBarDestination {
    override val label = R.string.statistics
    override val icon = sharedR.drawable.ic_analytics
    override val iconSelected = sharedR.drawable.ic_analytics_filled
}

@Serializable
data object ProfileDestination: BottomBarDestination {
    override val label = R.string.you
    override val icon = sharedR.drawable.ic_person
    override val iconSelected = sharedR.drawable.ic_person_filled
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
                        sharedR.drawable.ic_history,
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
        // Only split when a page is opened, like Statistics
        entry<ProfileDestination>(
            metadata = FadeThroughTransition + ListDetailSceneStrategy.listPane(sceneKey = ProfileDetailSceneKey)
        ) {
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