package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.grpc.WorkoutServiceGrpcKt
import agdesigns.elevatefitness.data.PhoneWorkoutRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.getProgramDisplayName
import android.util.Log
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.grpc.server.BaseGrpcDataService
import com.google.protobuf.Empty
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlin.math.min

@OptIn(ExperimentalHorologistApi::class)
class WearWorkoutDataService: BaseGrpcDataService<WorkoutServiceGrpcKt.WorkoutServiceCoroutineImplBase>() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkoutServiceEntryPoint {
        fun registry(): WearDataLayerRegistry
        fun workoutRepository(): PhoneWorkoutRepository
        fun repository(): Repository
        fun preferences(): PreferenceRepository
    }

    private val entryPoint: WorkoutServiceEntryPoint by lazy {
        EntryPointAccessors.fromApplication(
            applicationContext,
            WorkoutServiceEntryPoint::class.java
        )
    }

    override val registry: WearDataLayerRegistry by lazy {
        entryPoint.registry()
    }

    override fun buildService(): WorkoutServiceGrpcKt.WorkoutServiceCoroutineImplBase {
        val repository = entryPoint.workoutRepository()

        return object : WorkoutServiceGrpcKt.WorkoutServiceCoroutineImplBase() {

            override suspend fun setCompleted(request: Workout.SetCompleted): Workout.SetCompletedResponse {
                Log.d("WearWorkoutDataService", "Received set completed request: $request")
                val success = repository.handleSetCompleted(request)
                return Workout.SetCompletedResponse.newBuilder()
                    .setSuccess(success)
                    .setMessage("Set recorded")
                    .build()
            }

            override suspend fun workoutActive(request: Empty): Workout.WorkoutActiveResponse {
                return Workout.WorkoutActiveResponse.newBuilder()
                    .setActive(repository.ongoingWorkout)
                    .build()
            }

            override suspend fun completeWorkout(request: Workout.CompleteWorkout): Workout.WorkoutSummary {
                return repository.handleCompleteWorkout(request)
            }

            override suspend fun editSet(request: Workout.EditSetRequest): Workout.EditSetResponse {
                return Workout.EditSetResponse.newBuilder()
                    .setSuccess(repository.handleEditSet(request))
                    .build()
            }

            override suspend fun getPrograms(request: Empty): Workout.ProgramList {
                return buildProgramList()
            }

            override suspend fun acceptModification(request: Workout.AcceptedModification): Empty {
                repository.handleAcceptModification(request.exerciseIndex)
                return Empty.newBuilder().build()
            }

            override suspend fun addSet(request: Workout.AddSetRequest): Empty {
                repository.handleAddSet(request)
                return Empty.newBuilder().build()
            }

            override suspend fun extendRest(request: Workout.ExtendRestRequest): Empty {
                repository.handleExtendRest(request.additionalSeconds)
                return Empty.newBuilder().build()
            }

        }
    }

    /** The programs of the current plan, in plan order, for the watch to start one of them. */
    private suspend fun buildProgramList(): Workout.ProgramList {
        val repository = entryPoint.repository()
        val preferences = entryPoint.preferences()
        val builder = Workout.ProgramList.newBuilder()
        // a stale id (e.g., deleted by a restore, or already finished) is not a workout in progress
        val currentWorkoutId = preferences.getCurrentWorkout().first()
        builder.workoutInProgress = currentWorkoutId != null &&
                repository.getWorkoutRecord(currentWorkoutId).first()?.isFinished == false
        val planId = preferences.getCurrentPlan().first() ?: return builder.build()
        val plan = repository.getPlan(planId).first() ?: return builder.build()
        val programs = repository.getPrograms(planId).first().sortedBy { it.orderInWorkoutPlan }
        if (programs.isEmpty())
            return builder.setPlanName(plan.name).build()
        val exercisesByProgram = repository.getProgramExercisesAndInfo(programs.map { it.programId })
            .first()
            .groupBy { it.extProgramId }
        // same rule as WorkoutViewModel.inferProgramId
        val nextIndex = min(plan.currentProgram, programs.size - 1)
        return builder
            .setPlanName(plan.name)
            .addAllPrograms(programs.mapIndexed { index, program ->
                Workout.ProgramSummary.newBuilder()
                    .setProgramId(program.programId)
                    .setName(getProgramDisplayName(program.name, applicationContext))
                    .addAllExerciseNames(
                        exercisesByProgram[program.programId].orEmpty()
                            .sortedBy { it.orderInProgram }
                            .map { it.name }
                    )
                    .setIsNext(index == nextIndex)
                    .build()
            })
            .build()
    }
}