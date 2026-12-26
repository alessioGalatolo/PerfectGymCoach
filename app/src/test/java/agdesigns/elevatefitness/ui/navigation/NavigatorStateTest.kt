package agdesigns.elevatefitness.ui.navigation

import agdesigns.elevatefitness.ui.screens.profile.ProfilePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The screens that are open again after Android closes the app. */
class NavigatorStateTest {
    private fun navigator(vararg routes: Route) = DestinationsNavigator(HomeDestination).apply {
        navigate(HomeDestination)
        routes.forEach { navigate(it) }
    }

    private fun DestinationsNavigator.reopened() =
        DestinationsNavigator(HomeDestination).also { it.restoreState(saveState()) }

    @Test
    fun samePageIsOpen() {
        val page = ProfilePageDestination(ProfilePage.DATA_PRIVACY)
        val restored = navigator(ProfileDestination, page).reopened()
        assertEquals(ProfileDestination, restored.topLevelKey)
        assertEquals(listOf(HomeDestination, ProfileDestination, page), restored.visibleBackStack.toList())
        restored.navigateUp()
        assertEquals(ProfileDestination, restored.visibleBackStack.last())
        restored.navigateUp()
        assertEquals(listOf<Route>(HomeDestination), restored.visibleBackStack.toList())
    }

    @Test
    fun hiddenStacksAreKept() {
        val original = navigator(
            StatisticsDestination, ExerciseStatsDestination(3, ExerciseStatsPane.StatisticsDetail),
            HistoryDestination, WorkoutRecapDestination(7), HomeDestination,
            AddProgramDestination(1), AddProgramExerciseDestination("Legs", 2),
            ExercisesByMuscleDestination(programId = 2), ViewExercisesDestination(programId = 2, muscleOrdinal = 1)
        )
        val restored = original.reopened()
        assertEquals(original.topLevelKey, restored.topLevelKey)
        assertEquals(original.backStack.toList(), restored.backStack.toList())
        assertEquals(original.visibleBackStack.toList(), restored.visibleBackStack.toList())
    }

    @Test
    fun stackEndsBeforeAScreenThatCanNotBeOpenedAgain() {
        val restored = navigator(
            AddWorkoutPlanDestination(), CustomizePlanGenerationDestination, ArchivedPlansDestination
        ).reopened()
        assertEquals(listOf(HomeDestination, AddWorkoutPlanDestination()), restored.visibleBackStack.toList())
    }

    @Test
    fun aWorkoutIsNeverStartedAgain() {
        val original = navigator(HistoryDestination, WorkoutDestination(programId = 1, quickStart = true))
        assertNull(original.saveState())
        assertEquals(listOf<Route>(HomeDestination), original.reopened().backStack.toList())
    }

    @Test
    fun navigatorInUseIsNotReplaced() {
        val inUse = navigator(StatisticsDestination)
        inUse.restoreState(navigator(HistoryDestination).saveState())
        assertEquals(StatisticsDestination, inUse.topLevelKey)
    }
}
