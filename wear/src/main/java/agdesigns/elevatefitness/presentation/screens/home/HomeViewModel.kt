package agdesigns.elevatefitness.presentation.screens.home

import agdesigns.elevatefitness.shared.PairedPhone
import agdesigns.elevatefitness.shared.grpc.Workout
import agdesigns.elevatefitness.data.WearRepository
import agdesigns.elevatefitness.data.datastore.ShownRationaleStatus
import agdesigns.elevatefitness.shared.compareTo
import agdesigns.elevatefitness.shared.grpc.Info
import agdesigns.elevatefitness.shared.grpc.Info.VersionInfo
import agdesigns.elevatefitness.shared.grpc.PhoneInfoServiceGrpcKt
import agdesigns.elevatefitness.shared.grpc.WorkoutServiceGrpcKt
import io.grpc.StatusException
import kotlinx.coroutines.Job
import android.Manifest
import android.health.connect.HealthPermissions
import android.os.Build
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.ProtoDataStoreHelper.protoFlow
import com.google.android.horologist.data.WearDataLayerRegistry
import com.google.protobuf.Empty
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import io.grpc.Status
import javax.inject.Inject

data class HomeState(
    val workoutRunningFromPhone: Boolean = false,
    val phoneVersionInfo: VersionInfo? = null,
    val incompatibleVersion: Boolean = false,
    // null until the phone answers, or if it cannot (unreachable or too old)
    val programList: Workout.ProgramList? = null,
    val loadingPrograms: Boolean = false,
    // the phone could not be reached (or did not answer in time) and there is no list to show
    val programsUnreachable: Boolean = false,
    // the phone app is too old to send its programs
    val programsUnsupported: Boolean = false,
)

private const val PROGRAMS_TIMEOUT_MILLIS = 8_000L
private const val WORKOUT_ACTIVE_TIMEOUT_MILLIS = 5_000L

sealed class HomeEvent {
    data object RetryVersionCheck: HomeEvent()
    data object LoadPrograms: HomeEvent()
}


@OptIn(ExperimentalHorologistApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: WearRepository,
    private val registry: WearDataLayerRegistry,
    private val phoneInfoService: PhoneInfoServiceGrpcKt.PhoneInfoServiceCoroutineStub,
    private val workoutService: WorkoutServiceGrpcKt.WorkoutServiceCoroutineStub,
): ViewModel() {
    private var loadProgramsJob: Job? = null
    // answer to the last request, null if it failed
    private var latestPrograms: Workout.ProgramList? = null

    val permissionsNeeded = buildList {
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
            add(HealthPermissions.READ_HEART_RATE)
        else
            add(Manifest.permission.BODY_SENSORS)
    }
    val canShowRationales = combine(permissionsNeeded.map { permission ->
        repository.permissionStateDataStore.hasPreviouslyShownRationale(permission)
    }) {
        it.filter {
            it != ShownRationaleStatus.HAS_SHOWN
        }.mapIndexed { index, status ->
            permissionsNeeded[index] to status
        }.toMap()
    }

    val hasExactAlarm = repository.hasExactAlarm
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()
    // Whether to open the workout screen. The first value is the one stored on the watch, which may
    // be stale (the phone app was killed or the phone rebooted mid-workout): it is only trusted if
    // the phone confirms a workout is open. Later values are pushed by the phone right now.
    val activeWorkout: StateFlow<Boolean> = flow {
        var first = true
        registry.protoFlow<Workout.WorkoutStaticData>(PairedPhone)
            .map { it.activeWorkout }
            .distinctUntilChanged()
            .collect { active ->
                emit(if (active && first) isWorkoutOpenOnPhone() else active)
                first = false
            }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val permissionStateDataStore = repository.permissionStateDataStore

    init {
        checkPhoneAppVersion()
    }

    fun onEvent(event: HomeEvent){
        when (event) {
            is HomeEvent.RetryVersionCheck -> {
                checkPhoneAppVersion()
            }
            is HomeEvent.LoadPrograms -> {
                loadPrograms()
            }
        }

    }

    private suspend fun isWorkoutOpenOnPhone(): Boolean =
        withTimeoutOrNull(WORKOUT_ACTIVE_TIMEOUT_MILLIS) {
            try {
                workoutService.workoutActive(Empty.getDefaultInstance()).active
            } catch (e: StatusException) {
                Log.e("HomeViewModel", "Error checking the workout on the phone: ${e.message}")
                // a phone app without the check: keep the old behavior, trust the stored value
                e.status.code == Status.Code.UNIMPLEMENTED
            }
        } ?: false.also {
            Log.w("HomeViewModel", "Phone did not confirm the stored workout in time")
        }

    /**
     * Asks the phone, as the widget may be outdated: the program may not exist anymore, or a
     * workout may be in progress (starting another one would replace it).
     */
    suspend fun canStartProgram(programId: Long): Boolean {
        loadPrograms()
        loadProgramsJob?.join()
        // on failure the state keeps the last list, which cannot be trusted
        val programs = latestPrograms ?: return false
        return !programs.workoutInProgress && programs.programsList.any { it.programId == programId }
    }

    private fun loadPrograms() {
        if (loadProgramsJob?.isActive == true) return
        loadProgramsJob = viewModelScope.launch {
            _state.update { it.copy(loadingPrograms = true, programsUnreachable = false) }
            var unsupported = false
            // an unreachable phone makes the call fail only after about a minute
            val programList = withTimeoutOrNull(PROGRAMS_TIMEOUT_MILLIS) {
                try {
                    workoutService.getPrograms(Empty.getDefaultInstance())
                } catch (e: StatusException) {
                    // older phone apps do not implement it: keep the old "start on phone" screen
                    unsupported = e.status.code == Status.Code.UNIMPLEMENTED
                    Log.e("HomeViewModel", "Error getting programs: ${e.message}")
                    null
                }
            }
            latestPrograms = programList
            _state.update {
                // keep the last list if the phone is temporarily unreachable
                val list = programList ?: it.programList
                it.copy(
                    programList = list,
                    loadingPrograms = false,
                    programsUnsupported = unsupported,
                    programsUnreachable = list == null && !unsupported,
                )
            }
        }
    }

    fun checkPhoneAppVersion() {
        viewModelScope.launch {
            try {
                val versionInfo = phoneInfoService.versionInfo(Empty.newBuilder().build())
                _state.update {
                    it.copy(
                        phoneVersionInfo = versionInfo,
                        // whether this watch version is too updated for phone
                        incompatibleVersion = versionInfo.versionName <
                                Info.VersionName.newBuilder()
                                    .setMajor(0)
                                    .setMinor(0)
                                    .setPatch(8)
                                    .build()
                    )
                }
            } catch (e: Exception) {
                Log.e("HomeViewModel", "Error getting version info: ${e.message}")
            }
        }
    }
}