package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.getProgramDisplayName
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.urgentProtoDataStore
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.phone.PhoneDataLayerAppHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/**
 * Keeps the widgets (home screen and watch) up to date. The data they show only changes while the
 * app process is running, so observing it from there is enough. The exception is the current day,
 * which the widget providers cover with their periodic update.
 */
@OptIn(ExperimentalHorologistApi::class, ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class WidgetUpdater @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val registry: WearDataLayerRegistry,
    private val dataLayerHelper: PhoneDataLayerAppHelper,
    private val scope: CoroutineScope
) {
    // increased to draw the widgets again even if the data is the same
    private val refreshes = MutableStateFlow(0)
    private val watchStore by lazy { registry.urgentProtoDataStore<Workout.WidgetData>(scope) }

    fun start() {
        scope.launch {
            combine(state(), refreshes, ::Pair)
                // finishing a workout writes several tables one after the other
                .debounce(UPDATE_DEBOUNCE_MILLIS)
                .distinctUntilChanged()
                // e.g., the database is closed by a restore, right before the app restarts
                .catch { Log.e(TAG, "Stopped observing the widget data", it) }
                .collectLatest { (state, _) ->
                    updatePhoneWidgets(state)
                    updateWatchWidget(state)
                }
        }
    }

    fun refresh() {
        refreshes.value++
    }

    /** Draws all widgets now, for the widget providers: the process may be killed after them. */
    suspend fun updateNow() {
        try {
            val state = state().first()
            updatePhoneWidgets(state)
            updateWatchWidget(state)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error updating the widgets", e)
        }
    }

    private fun state(): Flow<WidgetState> = combine(
        nextWorkout(),
        workoutInProgress(),
        weekProgress(),
        ::WidgetState
    ).distinctUntilChanged()

    private fun nextWorkout(): Flow<NextWorkout?> =
        preferences.getCurrentPlan().distinctUntilChanged().flatMapLatest { planId ->
            if (planId == null) return@flatMapLatest flowOf(null)
            combine(repository.getPlan(planId), repository.getPrograms(planId)) { plan, programs ->
                // same rule as WorkoutViewModel.inferProgramId
                if (plan == null || programs.isEmpty()) null
                else programs.sortedBy { it.orderInWorkoutPlan }
                    .let { it[min(plan.currentProgram, it.size - 1)] }
            }.distinctUntilChanged().flatMapLatest { program ->
                if (program == null) flowOf(null)
                else combine(
                    repository.getProgramExercisesAndInfo(program.programId),
                    refreshes // names are translated
                ) { exercises, _ ->
                    NextWorkout(
                        programId = program.programId,
                        name = getProgramDisplayName(program.name, context),
                        exerciseNames = exercises.sortedBy { it.orderInProgram }.map { it.name }
                    )
                }
            }
        }

    // a stale id (e.g., deleted by a restore, or already finished) is not a workout in progress
    private fun workoutInProgress(): Flow<Boolean> =
        preferences.getCurrentWorkout().distinctUntilChanged().flatMapLatest { workoutId ->
            if (workoutId == null) flowOf(false)
            else repository.getWorkoutRecord(workoutId).map { it?.isFinished == false }
        }

    private fun weekProgress(): Flow<WeekProgress> = combine(
        repository.getWorkoutHistory(),
        repository.getPlanMapPrograms(),
        preferences.getCurrentPlan().distinctUntilChanged(),
        refreshes
    ) { workouts, planPrograms, currentPlanId, _ ->
        computeWeekProgress(
            workouts = workouts,
            programToPlan = planPrograms.flatMap { (plan, programs) ->
                programs.map { it.programId to plan.planId }
            }.toMap(),
            planSizes = planPrograms.entries.associate { it.key.planId to it.value.size },
            currentPlanId = currentPlanId,
            firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
            today = LocalDate.now()
        )
    }

    private suspend fun updatePhoneWidgets(state: WidgetState) {
        val manager = AppWidgetManager.getInstance(context) ?: return // no widgets on this device
        for (widget in HomeWidget.entries) {
            for (id in manager.getAppWidgetIds(ComponentName(context, widget.provider))) {
                try {
                    updatePhoneWidget(manager, id, widget, state)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error updating widget $id ($widget)", e)
                }
            }
        }
    }

    private suspend fun updatePhoneWidget(
        manager: AppWidgetManager,
        id: Int,
        widget: HomeWidget,
        state: WidgetState
    ) {
        val sizes = widgetSizes(context, manager, id)
        try {
            manager.updateAppWidget(id, renderWidget(context, sizes, widget, state))
        } catch (e: IllegalArgumentException) {
            // each version of Android has its own rules for documents: do not leave the widget blank
            Log.e(TAG, "Document of widget $id ($widget) refused, using a bitmap", e)
            manager.updateAppWidget(
                id, renderWidget(context, sizes, widget, state, asDocument = false)
            )
        }
    }

    private suspend fun updateWatchWidget(state: WidgetState) {
        try {
            if (dataLayerHelper.isAvailable())
                watchStore.urgentUpdateData { state.toProto() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error sending the widget data to the watch", e)
        }
    }

    companion object {
        private const val TAG = "WidgetUpdater"
        private const val UPDATE_DEBOUNCE_MILLIS = 500L
    }
}
