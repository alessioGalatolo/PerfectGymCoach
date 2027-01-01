package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.BuildConfig

import agdesigns.elevatefitness.shared.UrgentWearLocalDataStore
import agdesigns.elevatefitness.shared.WORKOUT_IMAGES_PATH
import agdesigns.elevatefitness.shared.WearBitmapArrayStore
import agdesigns.elevatefitness.shared.bitmapArrayStore
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.shared.grpc.WorkoutWearServiceGrpcKt
import agdesigns.elevatefitness.shared.urgentProtoDataStore
import android.content.Context
import android.content.Intent
import agdesigns.elevatefitness.utils.Log
import androidx.core.net.toUri
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.android.horologist.datalayer.phone.PhoneDataLayerAppHelper
import com.google.protobuf.Empty
import io.grpc.StatusException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.AppScope

@OptIn(ExperimentalHorologistApi::class)
@Inject
@SingleIn(AppScope::class)
class PhoneWorkoutRepository(
    private val registry: WearDataLayerRegistry,
    private val phoneToWatchService: WorkoutWearServiceGrpcKt.WorkoutWearServiceCoroutineStub,
    private val datalayerHelper: PhoneDataLayerAppHelper,
    private val context: Context
) {
    private val secondaryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // split static data (e.g., exercises) with data that is frequently changing to avoid too many messages
    class WearWorkoutStores(
        val static: UrgentWearLocalDataStore<Workout.WorkoutStaticData>,
        val dynamic: UrgentWearLocalDataStore<Workout.WorkoutDynamicData>,
        val images: WearBitmapArrayStore
    )

    private val wearStoresMutex = Mutex()
    private var wearStores: WearWorkoutStores? = null

    /**
     * The stores synced with the watch, null if the Wear API is not available (yet).
     * Created on first use, so a watch paired after the app started still gets synced.
     */
    suspend fun wearWorkoutStores(): WearWorkoutStores? = wearStoresMutex.withLock {
        wearStores ?: if (datalayerHelper.isAvailable()) {
            WearWorkoutStores(
                static = registry.urgentProtoDataStore<Workout.WorkoutStaticData>(coroutineScope = secondaryScope),
                dynamic = registry.urgentProtoDataStore<Workout.WorkoutDynamicData>(coroutineScope = secondaryScope),
                images = registry.bitmapArrayStore(
                    coroutineScope = secondaryScope,
                    path = WORKOUT_IMAGES_PATH
                )
            ).also { wearStores = it }
        } else null
    }


    /**
     * A set completed on the watch, waiting to be processed by the phone.
     * Either the consumer or a timeout claims it first: a timed out set is reported as failed to
     * the watch (which will retry it) and must then be skipped by the consumer.
     */
    class PendingSetCompletion(val request: Workout.SetCompleted) {
        private val claimed = AtomicBoolean(false)
        internal val processed = CompletableDeferred<Unit>()

        /** Returns false if the set timed out and must not be processed. */
        fun tryClaim(): Boolean = claimed.compareAndSet(false, true)

        fun markProcessed() {
            processed.complete(Unit)
        }

        internal fun tryCancel(): Boolean = claimed.compareAndSet(false, true)
    }

    // Channel - only ONE subscriber, all events delivered
    private val _setCompletions = Channel<PendingSetCompletion>(
        capacity = Channel.UNLIMITED
    )
    val setCompletions: ReceiveChannel<PendingSetCompletion> = _setCompletions

    /**
     * A request from the watch that waits for the phone to answer it, see [awaitResponse].
     * If the watch stops waiting, the request is still processed and the response dropped.
     */
    class PendingRequest<Req, Res>(val request: Req) {
        internal val response = CompletableDeferred<Res>()

        fun respond(value: Res) {
            response.complete(value)
        }
    }

    private suspend fun <Req, Res> Channel<PendingRequest<Req, Res>>.awaitResponse(
        request: Req,
        timeoutMillis: Long
    ): Res? {
        val pending = PendingRequest<Req, Res>(request)
        send(pending)
        return withTimeoutOrNull(timeoutMillis) { pending.response.await() }
    }

    private val _workoutCompletions = Channel<PendingRequest<Workout.CompleteWorkout, Workout.WorkoutSummary>>(
        capacity = Channel.UNLIMITED
    )
    /** Workouts finished from the watch, respond with what was recorded. */
    val workoutCompletions: ReceiveChannel<PendingRequest<Workout.CompleteWorkout, Workout.WorkoutSummary>> =
        _workoutCompletions

    private val _editSetRequests = Channel<PendingRequest<Workout.EditSetRequest, Boolean>>(
        capacity = Channel.UNLIMITED
    )
    /** Sets corrected from the watch, respond with whether the set was updated. */
    val editSetRequests: ReceiveChannel<PendingRequest<Workout.EditSetRequest, Boolean>> = _editSetRequests

    private val _acceptedModifications = Channel<Int>(
        capacity = Channel.UNLIMITED
    )
    val acceptedModifications: ReceiveChannel<Int> = _acceptedModifications

    private val _addSetRequests = Channel<Workout.AddSetRequest>(
        capacity = Channel.UNLIMITED
    )
    val addSetRequests: ReceiveChannel<Workout.AddSetRequest> = _addSetRequests

    private val _extendRestRequests = Channel<Long>(
        capacity = Channel.UNLIMITED
    )
    val extendRestRequests: ReceiveChannel<Long> = _extendRestRequests


    // the workout screen (view model) whose workout is ongoing. A screen may be destroyed long
    // after its workout ended (e.g., the phone was locked), possibly once the next workout has
    // started: only the owner can stop the ongoing workout
    @Volatile
    private var ongoingWorkoutOwner: Any? = null
    val ongoingWorkout: Boolean get() = ongoingWorkoutOwner != null

    /** Whether the workout of the open screen was started, false if it is only a preview. */
    @Volatile
    var ongoingWorkoutStarted = false
        private set

    suspend fun apiIsAvailable() = datalayerHelper.isAvailable()

    // Called by the gRPC service
    suspend fun handleSetCompleted(setCompleted: Workout.SetCompleted): Boolean {
        val pending = PendingSetCompletion(setCompleted)
        // Send to channel - will buffer if no one is collecting
        _setCompletions.send(pending)
        // only return once it has been processed
        if (withTimeoutOrNull(SET_COMPLETION_TIMEOUT_MILLIS) { pending.processed.await() } != null)
            return true
        // not processed in time: cancel it so that the watch's retry is not recorded twice
        if (pending.tryCancel())
            return false
        // consumer is processing it right now
        pending.processed.await()
        return true
    }

    /**
     * Returns what the phone recorded, or a summary that is not available if the workout could
     * not be finished in time (it is still finished afterwards).
     */
    suspend fun handleCompleteWorkout(completion: Workout.CompleteWorkout): Workout.WorkoutSummary =
        _workoutCompletions.awaitResponse(completion, WORKOUT_COMPLETION_TIMEOUT_MILLIS)
            ?: Workout.WorkoutSummary.getDefaultInstance()

    suspend fun handleEditSet(request: Workout.EditSetRequest): Boolean =
        _editSetRequests.awaitResponse(request, EDIT_SET_TIMEOUT_MILLIS) ?: false

    fun handleAcceptModification(modificationIndex: Int) {
        _acceptedModifications.trySend(modificationIndex)
    }

    fun handleAddSet(request: Workout.AddSetRequest) {
        _addSetRequests.trySend(request)
    }

    fun handleExtendRest(additionalSeconds: Long) {
        _extendRestRequests.trySend(additionalSeconds)
    }

    fun openWearWorkout() {
        // maybe open wear os app
//        if (!datalayerHelper.isAvailable())
//            return
        val openWearIntent = Intent(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            data = "${BuildConfig.WEAR_SCHEME}://startworkout".toUri()
        }
        val remoteActivityHelper = RemoteActivityHelper(context)
        remoteActivityHelper.startRemoteActivity(openWearIntent)
    }

    /** Task (window) of the ongoing workout: there can be many windows but only one workout. */
    private val _ongoingWorkoutTaskId = MutableStateFlow<Int?>(null)
    val ongoingWorkoutTaskId: StateFlow<Int?> = _ongoingWorkoutTaskId.asStateFlow()

    /**
     * Call it before opening a workout in the window of [taskId]. If the ongoing workout is in
     * another window it returns the task of that window, and the workout must not be opened.
     */
    fun claimWorkoutWindow(taskId: Int): Int? {
        val current = _ongoingWorkoutTaskId.value
        if (ongoingWorkout && current != null && current != taskId) return current
        _ongoingWorkoutTaskId.value = taskId
        return null
    }

    fun startOngoingWorkout(owner: Any) {
        ongoingWorkoutOwner = owner
        ongoingWorkoutStarted = false
    }

    fun setOngoingWorkoutStarted(owner: Any) {
        if (ongoingWorkoutOwner === owner) ongoingWorkoutStarted = true
    }

    /**
     * Stops the ongoing workout on the watch too. Does nothing if [owner] is not the one that
     * started the ongoing workout, returns whether it was.
     */
    fun stopOngoingWorkout(owner: Any): Boolean {
        if (ongoingWorkoutOwner !== owner) return false
        ongoingWorkoutOwner = null
        _ongoingWorkoutTaskId.value = null
        ongoingWorkoutStarted = false
        secondaryScope.launch {
            if (!datalayerHelper.isAvailable())
                return@launch
            // a new workout may have started in the meantime, it must not be stopped
            if (ongoingWorkout) return@launch
            try {
                phoneToWatchService.stopWorkout(Empty.getDefaultInstance())
            } catch (e: StatusException) {
                Log.e("PhoneWorkoutRepository", "Error stopping ongoing workout", e)
            }
            clearWatchWorkout()
        }
        return true
    }

    /**
     * Tells the watch that no workout is open, unless one is. Checked under the store's lock, so a
     * workout screen that opens meanwhile (and claims [ongoingWorkout] before writing) always wins.
     */
    suspend fun clearWatchWorkout() {
        wearWorkoutStores()?.static?.urgentUpdateData { current ->
            if (ongoingWorkout) current
            else Workout.WorkoutStaticData.newBuilder()
                .setActiveWorkout(false)
                .build()
        }
    }

    /**
     * Called when the app process starts. A workout screen can only exist in a running process, so
     * an "active workout" left on the watch now is stale: the process was killed (or the phone
     * rebooted) before the screen could clear it.
     */
    fun clearStaleWatchWorkout() {
        secondaryScope.launch {
            try {
                if (!datalayerHelper.isAvailable()) return@launch
                clearWatchWorkout()
            } catch (e: Exception) {
                Log.e("PhoneWorkoutRepository", "Error clearing stale watch workout", e)
            }
        }
    }

    companion object {
        private const val SET_COMPLETION_TIMEOUT_MILLIS = 2_200L
        // finishing writes the workout and computes its achievements
        private const val WORKOUT_COMPLETION_TIMEOUT_MILLIS = 8_000L
        private const val EDIT_SET_TIMEOUT_MILLIS = 2_200L
    }
}