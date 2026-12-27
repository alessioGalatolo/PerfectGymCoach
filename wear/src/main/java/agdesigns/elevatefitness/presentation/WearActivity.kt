package agdesigns.elevatefitness.presentation

import agdesigns.elevatefitness.BuildConfig

import agdesigns.elevatefitness.data.WearRepository
import agdesigns.elevatefitness.data.hasWorkoutPermissions
import agdesigns.elevatefitness.presentation.screens.home.Home
import agdesigns.elevatefitness.presentation.screens.select_values.SelectValuesScreen
import agdesigns.elevatefitness.presentation.screens.workout.Workout
import agdesigns.elevatefitness.presentation.screens.workout.WorkoutViewModel
import agdesigns.elevatefitness.widget.programToStart
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import agdesigns.elevatefitness.presentation.theme.PerfectGymCoachTheme
import android.util.Log
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.AppScaffold
import dagger.hilt.android.AndroidEntryPoint
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
sealed interface Destination: NavKey {
    @Serializable
    data object HomeDestination: Destination

    @Serializable
    data object WorkoutDestination: Destination

    @Serializable
    data object SelectValuesDestination: Destination
}

@AndroidEntryPoint
class WearActivity : ComponentActivity() {

    @Inject
    lateinit var wearRepository: WearRepository

    // program to start on the phone, asked by the widget. Null once handled
    private var programToStart by mutableStateOf<Long?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        programToStart = programToStart(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // not when recreated or opened from the recent apps: the intent is still the same one
        val isOldIntent = savedInstanceState != null ||
                intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!isOldIntent)
            programToStart = programToStart(intent)

        // only intent we have now is to autoopen workout "elevatefitnesswear://startworkout"
        val isOpenWorkoutIntent = intent.data?.let {
            it.scheme == BuildConfig.WEAR_SCHEME && it.authority == "startworkout"
        } ?: false

        // only home asks for the permissions, and without them no health data is recorded: on a new
        // installation go through it, then it opens the workout
        val askPermissionsFirst = isOpenWorkoutIntent && !hasWorkoutPermissions()

        val initialStack = if (isOpenWorkoutIntent && !askPermissionsFirst) {
            listOf(Destination.HomeDestination, Destination.WorkoutDestination)
        } else {
            listOf(Destination.HomeDestination)
        }.toTypedArray()

        installSplashScreen()

        super.onCreate(savedInstanceState)

        setContent {
            val activityAmbientModeManager = rememberAmbientModeManager()
            CompositionLocalProvider(LocalAmbientModeManager provides activityAmbientModeManager) {
                PerfectGymCoachTheme {
                    ProvideVicoTheme(
                        rememberM3VicoTheme(
                            columnCartesianLayerColors = MaterialTheme.colorScheme.run { listOf(primary, secondary, tertiary) },
                            lineColor = MaterialTheme.colorScheme.outline,
                            textColor = MaterialTheme.colorScheme.onBackground,
                        )
                    ) {
                        val backStack = rememberNavBackStack(*initialStack)
                        val strategy = rememberSwipeDismissableSceneStrategy<NavKey>()
                        LaunchedEffect(programToStart) {
                            // a workout is open: starting another one would replace it
                            if (backStack.lastOrNull() != Destination.HomeDestination)
                                programToStart = null
                        }
                        AppScaffold {
                            NavDisplay(
                                backStack = backStack,
                                sceneStrategies = listOf(strategy),
                                entryProvider = entryProvider {
                                    entry<Destination.HomeDestination> {
                                        Home(
                                            programToStart = programToStart,
                                            onProgramStartHandled = { programToStart = null },
                                            openWorkoutAfterPermissions = askPermissionsFirst,
                                            openWorkoutScreen = {
                                                // may be asked again while home is animating out
                                                if (backStack.lastOrNull() == Destination.HomeDestination)
                                                    backStack.add(Destination.WorkoutDestination)
                                            }
                                        )
                                    }
                                    entry<Destination.WorkoutDestination> {
                                        Workout(
                                            onBack = {
                                                backStack.removeAt(backStack.lastIndex)
                                            },
                                            navigateToSelectValues = {
                                                backStack.add(Destination.SelectValuesDestination)
                                            },
                                            terminate = {
                                                Log.d("WearActivity", "Terminating")
                                                this@WearActivity.finish()
                                            }
                                        )
                                    }
                                    entry<Destination.SelectValuesDestination> {
//                                        val parentEntry = remember(it) {
//                                            backStack.entryForKey(Destination.WorkoutDestination)
//                                        }
                                        val viewModel: WorkoutViewModel = hiltViewModel(/*parentEntry*/)
                                        SelectValuesScreen({
                                            backStack.removeAt(backStack.lastIndex)
                                        }, viewModel)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        wearRepository.bindForegroundOnlyService()
    }


    override fun onDestroy() {
        wearRepository.stopForegroundOnlyService()
        super.onDestroy()
    }
}
