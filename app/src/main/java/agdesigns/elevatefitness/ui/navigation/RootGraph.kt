package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.ui.common.OnShortcut
import agdesigns.elevatefitness.ui.common.PaneDragHandle
import agdesigns.elevatefitness.ui.common.Shortcut
import agdesigns.elevatefitness.ui.common.openNewWindow
import agdesigns.elevatefitness.ui.common.EscapeGoesBack
import androidx.compose.ui.res.painterResource
import androidx.annotation.DrawableRes
import androidx.compose.animation.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.utils.largeLandscapeDirective
import agdesigns.elevatefitness.utils.recalculateWindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberSupportingPaneSceneStrategy
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.collections.get


data class PrimaryActionContent(
    @DrawableRes val icon: Int,
    val labelId: Int,
    val showLabel: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalMaterial3AdaptiveApi::class
)
@Composable
fun RootDestinationGraph(
    navigator: DestinationsNavigator
) {
    val state = rememberNavigationSuiteScaffoldState()

    // history is the only bottom bar route which is allowed to be in a pane,
    // if it happens remove the nav bar
    val showNavBar by remember {
        derivedStateOf {
            navigator.topLevelKey in BOTTOM_BAR_ROUTES
                && navigator.visibleBackStack.none { it is WorkoutRecapDestination }
        }
    }
    LaunchedEffect(showNavBar) {
        if (showNavBar) state.show() else state.hide()
    }
    val screenToPrimaryActionContent = remember { mutableStateMapOf<Route, PrimaryActionContent>() }
    val navSuiteType =
        with(currentWindowAdaptiveInfoV2()) {
            when {
                windowSizeClass.minWidthDp == 0 -> NavigationSuiteType.ShortNavigationBarCompact
                windowSizeClass.minHeightDp == 0 -> NavigationSuiteType.ShortNavigationBarMedium
                windowSizeClass.minWidthDp == WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND
                    || windowSizeClass.minHeightDp >= windowSizeClass.minWidthDp ->
                        NavigationSuiteType.WideNavigationRailCollapsed
                else -> NavigationSuiteType.WideNavigationRailExpanded
            }
        }
    val currentScreen = navigator.visibleBackStack.lastOrNull()
    val primaryActionContent = screenToPrimaryActionContent[currentScreen]
    // Snapshot holds the last non-null content so the exit animation renders
    // the FAB icon while it fades out (after navigating away from a FAB screen).
    val snapshotContent = remember { mutableStateOf<PrimaryActionContent?>(null) }
    primaryActionContent?.let { snapshotContent.value = it }

    // FAB overlaps content only for bottom-bar nav types; rail types place it outside content area.
    val fabOverlapHeight = { when (navSuiteType) {
        NavigationSuiteType.NavigationBar,
        NavigationSuiteType.ShortNavigationBarCompact,
        NavigationSuiteType.ShortNavigationBarMedium -> if (snapshotContent.value?.showLabel == true) 56.dp + 16.dp else 80.dp + 16.dp
        else -> 0.dp
    } }

    val innerListDetail = rememberListDetailSceneStrategy<Any>(
        backNavigationBehavior = BackNavigationBehavior.PopUntilContentChange,
        directive = largeLandscapeDirective(),
        paneExpansionDragHandle = { PaneDragHandle(it) }
    )
    // Only activate the list-detail two-pane layout when a detailPane entry (marked with
    // DETAIL_PANE_METADATA_KEY) is actually in the back stack. Without this guard, any listPane
    // entry shown alone would split the screen with an empty pane on wide layouts.
    val listDetailStrategy = remember(innerListDetail) {
        SceneStrategy { entries: List<NavEntry<Any>> ->
            if (entries.none { it.metadata[DETAIL_PANE_METADATA_KEY] == true }) null
            else with(innerListDetail) { calculateScene(entries) }
        }
    }
    // Full-screen forms float as dialogs on large windows (but not on phones in landscape)
    val showFormsAsDialogs = currentWindowAdaptiveInfoV2().windowSizeClass.let {
        it.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) &&
                it.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)
    }
    val dialogSceneStrategy = remember(showFormsAsDialogs) {
        AdaptiveDialogSceneStrategy<Any>(showFormsAsDialogs)
    }
    val supportingPaneSceneStrategy = rememberSupportingPaneSceneStrategy<Any>(
        directive = largeLandscapeDirective(),
        paneExpansionDragHandle = { PaneDragHandle(it) }
    )
    val refreshContentFlow = remember { MutableSharedFlow<Any>(
        replay = 0,      // Number of values replayed to new subscribers
        extraBufferCapacity = 10  // Buffer for slow subscribers
    ) }

    val activity = LocalActivity.current
    EscapeGoesBack()
    OnShortcut(Shortcut.NEW_WINDOW) { activity?.let { openNewWindow(it) } }
    OnShortcut(Shortcut.PRIMARY_ACTION, enabled = primaryActionContent != null) {
        primaryActionContent?.onClick?.invoke()
    }
    val openTab = { destination: BottomBarDestination ->
        if (destination == navigator.topLevelKey) {
            navigator.navigateUpTo(destination)
        } else {
            navigator.navigate(destination)
        }
        if (navigator.visibleBackStack.lastOrNull() == destination) {
            refreshContentFlow.tryEmit(destination)
        }
    }
    BOTTOM_BAR_ROUTES.zip(Shortcut.TABS).forEach { (destination, shortcut) ->
        OnShortcut(shortcut, enabled = showNavBar) { openTab(destination) }
    }
    NavigationSuiteScaffold(
        state = state,
        navigationSuiteType = navSuiteType,
        navigationItems = {
            BOTTOM_BAR_ROUTES.forEach { destination ->
                val selected = destination == navigator.topLevelKey
                NavigationSuiteItem(
                    navigationSuiteType = navSuiteType,
                    icon = {
                        // the label is read from the item and the item announces "selected" itself
                        Icon(
                            painterResource(if (selected) destination.iconSelected else destination.icon),
                            contentDescription = null
                        )
                    },
                    label = { Text(stringResource(destination.label)) },
                    selected = selected,
                    onClick = { openTab(destination) }
                )
            }
        },
        primaryActionContent = {
            AnimatedVisibility(
                enter = fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
                        + scaleIn(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()) +
                        scaleOut(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
                visible = primaryActionContent != null
            ) {
                val content = snapshotContent.value ?: return@AnimatedVisibility
                when (navSuiteType) {
                    NavigationSuiteType.NavigationBar,
                    NavigationSuiteType.ShortNavigationBarCompact,
                    NavigationSuiteType.ShortNavigationBarMedium -> {
                        // The scaffold only insets the bar itself; keep the FAB clear of a
                        // navigation bar or cutout on the side (e.g. phone landscape).
                        val fabModifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        if (!content.showLabel) {
                            MediumFloatingActionButton(
                                onClick = { content.onClick() },
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = fabModifier
                            ) {
                                Icon(
                                    painter = painterResource(content.icon),
                                    contentDescription = stringResource(content.labelId),
                                    modifier = Modifier.size(
                                        FloatingActionButtonDefaults.MediumIconSize
                                    )
                                )
                            }
                        } else {
                            ExtendedFloatingActionButton(
                                text = { Text(stringResource(content.labelId)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(content.icon),
                                        contentDescription = null,
                                        modifier = Modifier.size(
                                            FloatingActionButtonDefaults.MediumIconSize
                                        )
                                    )
                                },
                                expanded = true,
                                onClick = { content.onClick() },
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = fabModifier
                            )
                        }
                    }
                    NavigationSuiteType.WideNavigationRailCollapsed -> {
                        // Bigger fabs go out of bounds
                        FloatingActionButton(
                            onClick = { content.onClick() },
                            containerColor = MaterialTheme.colorScheme.primary,
                            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                            modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.navigation_rail_item_padding))
                        ) {
                            Icon(
                                painter = painterResource(content.icon),
                                // no space for a label in the collapsed rail
                                contentDescription = stringResource(content.labelId),
                                modifier = Modifier.size(
                                    FloatingActionButtonDefaults.MediumIconSize
                                )
                            )
                        }
                    }
                    NavigationSuiteType.WideNavigationRailExpanded -> {
                        ExtendedFloatingActionButton(
                            onClick = { content.onClick() },
                            icon = {
                                Icon(
                                    painter = painterResource(content.icon),
                                    contentDescription = null,
                                )
                            },
                            text = { Text(stringResource(content.labelId)) },
                            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                            modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.navigation_rail_item_padding))
                        )
                    }
                    else -> {}
                }
            }
        },
        primaryActionContentHorizontalAlignment = Alignment.End
    ) {
        SharedTransitionLayout {
            val sharedTransitionScope = this
            val windowInsetsDecorator = remember(sharedTransitionScope) {
                NavEntryDecorator<Any> { entry ->
                    Box(
                        Modifier.fillMaxSize().recalculateWindowInsets(sharedTransitionScope)
                    ) { entry.Content() }
                }
            }
            // Decorate the entries of every stack so the ones that are not visible keep their
            // state, but only display the ones that back navigation will actually go through,
            // otherwise predictive back would preview the wrong destination.
            val allEntries = rememberDecoratedNavEntries<Any>(
                backStack = navigator.backStack,
                entryDecorators = listOf(
                    // Add the default decorators for managing scenes and saving state
                    rememberSaveableStateHolderNavEntryDecorator(),
                    // Then add the view model store decorator
                    rememberViewModelStoreNavEntryDecorator(),
                    // Window insets are window-wide, so an entry shown in a pane that does not
                    // touch a screen edge would still pad for that edge (e.g. the right pane in
                    // phone landscape padding for a navigation bar on the left). Recompute the
                    // insets from where each entry is actually placed.
                    windowInsetsDecorator
                ),
                entryProvider = entryProvider<Any> {
                    bottomBarEntryBuilder(
                        navigator,
                        setPrimaryAction = { source, content ->
                            screenToPrimaryActionContent[source] = content
                        },
                        refreshContentFlow = refreshContentFlow,
                        fabOverlapHeight = fabOverlapHeight,
                    )
                    deepScreensEntryBuilder(
                        navigator,
                        setPrimaryAction = { source, content ->
                            screenToPrimaryActionContent[source] = content
                        },
                        fabOverlapHeight = fabOverlapHeight,
                    )
                    workoutScreenEntryBuilder(navigator)
                }
            )
            // allEntries is index-aligned with navigator.backStack
            val visibleKeys = navigator.visibleBackStack
            val entries = allEntries.filterIndexed { i, _ ->
                val key = navigator.backStack.getOrNull(i)
                visibleKeys.any { it === key }
            }
            NavDisplay(
                entries = entries,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                onBack = { if (navigator.navigateUp()) activity?.finish() },
                sceneStrategies = listOf(
                    dialogSceneStrategy,
                    supportingPaneSceneStrategy,
                    listDetailStrategy
                ),
                sharedTransitionScope = this,
                // Fallback for entries without transition metadata
                transitionSpec = { fadeOverForward() },
                popTransitionSpec = { fadeOverBackward() },
                predictivePopTransitionSpec = { fadeOverBackward() }
            )
        }
    }
}