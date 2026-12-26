package agdesigns.elevatefitness.ui.screens.profile

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.BackupRepository
import agdesigns.elevatefitness.data.HealthConnectRepository
import agdesigns.elevatefitness.data.PreferenceRepository
import agdesigns.elevatefitness.data.AI_PERSONALITY_DEFAULT
import agdesigns.elevatefitness.data.OnDeviceAiRepository
import agdesigns.elevatefitness.data.OnDeviceAiStatus
import agdesigns.elevatefitness.data.Repository
import agdesigns.elevatefitness.data.db.entity.BodyWeight
import agdesigns.elevatefitness.data.db.entity.Gym
import agdesigns.elevatefitness.data.SensorRecordingsRepository
import agdesigns.elevatefitness.shared.SmartRestParams
import agdesigns.elevatefitness.utils.Milestones
import agdesigns.elevatefitness.utils.computeMilestones
import agdesigns.elevatefitness.utils.isBackupDue
import agdesigns.elevatefitness.shared.grpc.WearInfoServiceGrpcKt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import agdesigns.elevatefitness.data.db.entity.Sex
import agdesigns.elevatefitness.data.db.entity.Theme
import android.os.Build
import android.net.Uri
import android.util.Log
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.datalayer.phone.PhoneDataLayerAppHelper
import com.google.protobuf.Empty
import dagger.hilt.android.lifecycle.HiltViewModel
import io.grpc.StatusException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlin.math.pow

data class ProfileState(
    val weight: Float = 0f,
    val userBirthday: ZonedDateTime = ZonedDateTime.now(),
    val height: Float = 0f,
    val sex: Sex = Sex.OTHER,
    val theme: Theme = Theme.SYSTEM,
    val name: String = "",
    val imperialSystem: Boolean = false,
    val incrementBodyweight: Float = 0f,
    val incrementBarbell: Float = 0f,
    val incrementDumbbell: Float = 0f,
    val incrementMachine: Float = 0f,
    val incrementCable: Float = 0f,
    val language: String? = null,
    val isBackupLoading: Boolean = false,
    val isPreferencesBackupLoading: Boolean = false,
    val backupOutcomeResId: Int? = null,
    // a backup of the db was restored, the app must restart to use it
    val databaseRestored: Boolean = false,
    val lockHorizontalScroll: Boolean = false,
    val autoOpenWear: Boolean = false,
    val crashReporting: Boolean = true,
    val isHealthConnectAvailable: Boolean = false,
    val hasHealthConnectPermissions: Boolean = false,
    val hasSomeHealthConnectPermissions: Boolean = false,
    // body weight kept in sync with health connect (turned on and allowed)
    val healthConnectWeightSync: Boolean = false,
    // older weights need one more Health Connect permission
    val canImportPastWeights: Boolean = false,
    val weightImportOutcome: WeightImportOutcome? = null,
    // number of past workouts not yet in health connect, non-null while the backfill offer is shown
    val healthConnectBackfillOffer: Int? = null,
    val healthConnectBackfillProgress: HealthConnectBackfillProgress? = null,
    val healthConnectBackfillOutcome: HealthConnectBackfillOutcome? = null,
    val suggestRepsWeight: Boolean = true,
    val suggestWorkoutModifications: Boolean = true,
    val inRestHints: Boolean = true,
    val tempoRomTracking: Boolean = false,
    val smartRest: Boolean = false,
    val developerMode: Boolean = false,
    val recordSensorData: Boolean = false,
    val sensorRecordingsCount: Int = 0,
    val isSensorRecordingsExportLoading: Boolean = false,
    val smartRestParams: SmartRestParams = SmartRestParams(),
    val wearKeepScreenOn: Boolean = false,
    val hasConnectedWatch: Boolean = false,
    val wearSupportsTempoRom: Boolean? = null,
    val onDeviceAi: Boolean = false,
    // the coach writes best in English, the user has to accept it to turn it on
    val onDeviceAiNotInEnglish: Boolean = false,
    val onDeviceAiPersonality: Int = AI_PERSONALITY_DEFAULT,
    val onDeviceAiStatus: OnDeviceAiStatus = OnDeviceAiStatus.UNKNOWN,
    val onDeviceAiDownloadedBytes: Long? = null,
    val onDeviceAiModelName: String? = null,
    val gyms: List<Gym> = emptyList(),
    // oldest first
    val weightHistory: List<BodyWeight> = emptyList(),
    // null if there are no workouts yet
    val milestones: Milestones? = null,
    val lastBackup: ZonedDateTime? = null,
) {
    val isBackupDue: Boolean
        get() = isBackupDue(lastBackup, milestones?.workouts?.current?.toInt() ?: 0)

    /** 0 if the height is not known */
    val bmi: Float get() = if (height != 0f) weight / (height / 100).pow(2) else 0f
}

data class HealthConnectBackfillProgress(val done: Int, val total: Int)

data class HealthConnectBackfillOutcome(val exported: Int, val failed: Int)

/** [imported] is null if the weights could not be read, e.g. the permission was denied */
data class WeightImportOutcome(val imported: Int?)

sealed class ProfileEvent{
    data object PastWeightsPermissionResult: ProfileEvent()

    data object ResetWeightImportOutcome: ProfileEvent()

    data object RestartAfterRestore: ProfileEvent()

    data class UpdateWeight(val newWeight: Float): ProfileEvent()

    data class DeleteWeight(val bodyWeightId: Long): ProfileEvent()

    data class UpdateBirthday(val newBirthday: ZonedDateTime): ProfileEvent()

    data class UpdateHeight(val newHeight: Float): ProfileEvent()

    data class UpdateName(val newName: String): ProfileEvent()

    data class UpdateSex(val newSex: Sex): ProfileEvent()

    data class UpdateTheme(val newTheme: Theme): ProfileEvent()

    data class UpdateIncrementBodyweight(val newIncrement: Float): ProfileEvent()

    data class UpdateIncrementBarbell(val newIncrement: Float): ProfileEvent()

    data class UpdateIncrementDumbbell(val newIncrement: Float): ProfileEvent()

    data class UpdateIncrementMachine(val newIncrement: Float): ProfileEvent()

    data class UpdateIncrementCable(val newIncrement: Float): ProfileEvent()

    data class SwitchImperialSystem(val newValue: Boolean): ProfileEvent()

    data class ToggleLockHorizontalScroll(val newValue: Boolean): ProfileEvent()

    data class ToggleAutoOpenWear(val newValue: Boolean): ProfileEvent()

    data class ToggleCrashReporting(val newValue: Boolean): ProfileEvent()

    data class ChangeLanguage(val newLanguage: String?): ProfileEvent()

    data class ExportDatabase(val fileUri: Uri): ProfileEvent()

    data class ImportDatabase(val fileUri: Uri): ProfileEvent()

    data class ExportPreferences(val fileUri: Uri): ProfileEvent()

    data class ImportPreferences(val fileUri: Uri): ProfileEvent()

    data object ResetOutcomeMessage: ProfileEvent()

    data object RefreshHealthConnectStatus : ProfileEvent()

    // sent after the user went through the health connect permission screen
    data object HealthConnectPermissionsResult : ProfileEvent()

    // the user picked whether to sync the weight in the dialog explaining the permissions,
    // before the permissions are requested
    data class SetHealthConnectWeightSync(val enabled: Boolean) : ProfileEvent()

    data object ConfirmHealthConnectBackfill : ProfileEvent()

    data object DismissHealthConnectBackfill : ProfileEvent()

    data object ResetHealthConnectBackfillOutcome : ProfileEvent()

    data class ToggleSuggestRepsWeight(val newValue: Boolean): ProfileEvent()

    data class ToggleSuggestWorkoutModifications(val newValue: Boolean): ProfileEvent()

    data class ToggleInRestHints(val newValue: Boolean): ProfileEvent()

    data class ToggleTempoRomTracking(val newValue: Boolean): ProfileEvent()

    data class ToggleSmartRest(val newValue: Boolean): ProfileEvent()

    data class ToggleDeveloperMode(val newValue: Boolean): ProfileEvent()

    data class UpdateSmartRestParams(val newValue: SmartRestParams): ProfileEvent()

    data class ToggleRecordSensorData(val newValue: Boolean): ProfileEvent()

    data class ExportSensorRecordings(val fileUri: Uri): ProfileEvent()

    data object DeleteSensorRecordings: ProfileEvent()

    data class ToggleWearKeepScreenOn(val newValue: Boolean): ProfileEvent()

    data class ToggleOnDeviceAi(val newValue: Boolean): ProfileEvent()
    data class SetOnDeviceAiPersonality(val newValue: Int): ProfileEvent()
}

@OptIn(ExperimentalHorologistApi::class)
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
    private val repository: Repository,
    private val preferences: PreferenceRepository,
    private val healthConnectRepository: HealthConnectRepository,
    private val sensorRecordingsRepository: SensorRecordingsRepository,
    private val phoneDataLayerAppHelper: PhoneDataLayerAppHelper,
    private val wearInfoService: WearInfoServiceGrpcKt.WearInfoServiceCoroutineStub,
    private val onDeviceAi: OnDeviceAiRepository,
): ViewModel() {
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getGyms().collect { gyms -> _state.update { it.copy(gyms = gyms) } }
        }
        viewModelScope.launch {
            combine(
                preferences.getOnDeviceAi(),
                preferences.getOnDeviceAiPersonality(),
                onDeviceAi.status,
                onDeviceAi.downloadedBytes,
                onDeviceAi.modelName
            ) { enabled, personality, status, downloadedBytes, modelName ->
                _state.update {
                    it.copy(
                        onDeviceAi = enabled,
                        onDeviceAiPersonality = personality,
                        onDeviceAiStatus = status,
                        onDeviceAiDownloadedBytes = downloadedBytes,
                        onDeviceAiModelName = modelName
                    )
                }
            }.collect()
        }
        viewModelScope.launch {
            onDeviceAi.refreshLanguage()
            onDeviceAi.notInEnglish.collect { notInEnglish ->
                _state.update { it.copy(onDeviceAiNotInEnglish = notInEnglish) }
            }
        }
        viewModelScope.launch {
            val aiStatus = onDeviceAi.refreshStatus()
            // e.g. a previous download failed or was interrupted
            if (aiStatus == OnDeviceAiStatus.DOWNLOADABLE && preferences.getOnDeviceAi().first()) {
                onDeviceAi.downloadModel()
            }
        }
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isHealthConnectAvailable = healthConnectRepository.isAvailable,
                    hasHealthConnectPermissions = healthConnectRepository.hasWorkoutPermissions(),
                    hasSomeHealthConnectPermissions = healthConnectRepository.hasSomeWorkoutPermissions(),
                    healthConnectWeightSync = healthConnectRepository.isWeightSyncActive(),
                    canImportPastWeights = healthConnectRepository.needsPastDataPermission()
                )
            }
        }
        viewModelScope.launch {
            combine(
                preferences.getUserWeight(),
                preferences.getUserHeight(),
                preferences.getUserSex(),
                preferences.getUserName(),
                preferences.getUserBirthday(),
                preferences.getImperialSystem(),
                preferences.getTheme(),
                preferences.getBodyweightIncrement(),
                preferences.getBarbellIncrement(),
                preferences.getDumbbellIncrement(),
                preferences.getMachineIncrement(),
                preferences.getCableIncrement(),
                preferences.getLanguage(),
                preferences.getLockHorizontalScroll(),
                preferences.getAutoOpenWear(),
                preferences.getSuggestRepsWeight(),
                preferences.getSuggestWorkoutModifications(),
                preferences.getInRestHints(),
                preferences.getTempoRomTracking(),
                preferences.getWearKeepScreenOn(),
                preferences.getSmartRest(),
                preferences.getDeveloperMode(),
                preferences.getSmartRestParams(),
                preferences.getRecordSensorData(),
                preferences.getCrashReporting(),
            ) { values: Array<Any?> ->
                _state.update {
                    it.copy(
                        weight = values[0] as Float,
                        height = values[1] as Float,
                        sex = values[2] as Sex,
                        name = values[3] as String,
                        userBirthday = values[4] as ZonedDateTime,
                        imperialSystem = values[5] as Boolean,
                        theme = values[6] as Theme,
                        incrementBodyweight = values[7] as Float,
                        incrementBarbell = values[8] as Float,
                        incrementDumbbell = values[9] as Float,
                        incrementMachine = values[10] as Float,
                        incrementCable = values[11] as Float,
                        language = values[12] as String?,
                        lockHorizontalScroll = values[13] as Boolean,
                        autoOpenWear = values[14] as Boolean,
                        suggestRepsWeight = values[15] as Boolean,
                        suggestWorkoutModifications = values[16] as Boolean,
                        inRestHints = values[17] as Boolean,
                        tempoRomTracking = values[18] as Boolean,
                        wearKeepScreenOn = values[19] as Boolean,
                        smartRest = values[20] as Boolean,
                        developerMode = values[21] as Boolean,
                        smartRestParams = values[22] as SmartRestParams,
                        recordSensorData = values[23] as Boolean,
                        crashReporting = values[24] as Boolean,
                    )
                }
            }.collect()
        }
        viewModelScope.launch {
            val apiAvailable = phoneDataLayerAppHelper.isAvailable()

            if (apiAvailable) {
                try {
                    val hasDevice = phoneDataLayerAppHelper.connectedNodes().isNotEmpty()
                    _state.update { it.copy(hasConnectedWatch = hasDevice) }
                    val canTempoRomTrack = wearInfoService.getCapabilities(Empty.getDefaultInstance()).tempoRomTracking
                    _state.update {
                        it.copy(
                            wearSupportsTempoRom = canTempoRomTrack
                        )
                    }
                } catch (e: StatusException) {
                    Log.w("ProfileViewModel", "Watch capability check failed", e)
                }
            }
        }
        viewModelScope.launch {
            healthConnectRepository.importNewerWeight()
        }
        viewModelScope.launch {
            repository.getBodyWeightHistory().collect { history ->
                _state.update { it.copy(weightHistory = history) }
            }
        }
        viewModelScope.launch {
            repository.getWorkoutHistory().map(::computeMilestones).flowOn(Dispatchers.Default)
                .collect { milestones -> _state.update { it.copy(milestones = milestones) } }
        }
        viewModelScope.launch {
            preferences.getLastBackup().collect { date -> _state.update { it.copy(lastBackup = date) } }
        }
        // recordings may have arrived from the watch while the app was not showing
        sensorRecordingsRepository.refreshCount()
        viewModelScope.launch {
            sensorRecordingsRepository.count.collect { count ->
                _state.update { it.copy(sensorRecordingsCount = count) }
            }
        }
    }

    fun onEvent(event: ProfileEvent){
        when (event) {
            is ProfileEvent.UpdateName -> {
                viewModelScope.launch {
                    preferences.setUserName(event.newName)
                }
            }
            is ProfileEvent.UpdateSex -> {
                viewModelScope.launch {
                    preferences.setUserSex(event.newSex)
                }
            }
            is ProfileEvent.UpdateWeight -> {
                viewModelScope.launch {
                    healthConnectRepository.updateUserWeight(event.newWeight)
                }
            }
            is ProfileEvent.PastWeightsPermissionResult -> {
                viewModelScope.launch {
                    val denied = healthConnectRepository.needsPastDataPermission()
                    val imported = if (denied) null else healthConnectRepository.importNewerWeight()
                    _state.update {
                        it.copy(
                            canImportPastWeights = denied,
                            weightImportOutcome = WeightImportOutcome(imported)
                        )
                    }
                }
            }
            is ProfileEvent.ResetWeightImportOutcome -> {
                _state.update { it.copy(weightImportOutcome = null) }
            }
            is ProfileEvent.DeleteWeight -> {
                viewModelScope.launch {
                    healthConnectRepository.deleteWeight(event.bodyWeightId)
                }
            }
            is ProfileEvent.UpdateHeight -> {
                viewModelScope.launch {
                    preferences.setUserHeight(event.newHeight)
                }
            }
            is ProfileEvent.UpdateBirthday -> {
                viewModelScope.launch {
                    preferences.setUserBirthday(event.newBirthday)
                }
            }
            is ProfileEvent.SwitchImperialSystem -> {
                viewModelScope.launch {
                    preferences.setImperialSystem(event.newValue)
                }
            }
            is ProfileEvent.ToggleLockHorizontalScroll -> {
                viewModelScope.launch {
                    preferences.setLockHorizontalScroll(event.newValue)
                }
            }
            is ProfileEvent.ToggleAutoOpenWear -> {
                viewModelScope.launch {
                    preferences.setAutoOpenWear(event.newValue)
                }
            }
            is ProfileEvent.ToggleCrashReporting -> {
                viewModelScope.launch {
                    preferences.setCrashReporting(event.newValue)
                }
            }
            is ProfileEvent.UpdateTheme -> {
                viewModelScope.launch {
                    preferences.setTheme(event.newTheme)
                }
            }
            is ProfileEvent.UpdateIncrementBarbell -> {
                viewModelScope.launch {
                    preferences.setBarbellIncrement(event.newIncrement)
                }
            }
            is ProfileEvent.UpdateIncrementBodyweight -> {
                viewModelScope.launch {
                    preferences.setBodyweightIncrement(event.newIncrement)
                }
            }
            is ProfileEvent.UpdateIncrementCable -> {
                viewModelScope.launch {
                    preferences.setCableIncrement(event.newIncrement)
                }
            }
            is ProfileEvent.UpdateIncrementDumbbell -> {
                viewModelScope.launch {
                    preferences.setDumbbellIncrement(event.newIncrement)
                }
            }
            is ProfileEvent.UpdateIncrementMachine -> {
                viewModelScope.launch {
                    preferences.setMachineIncrement(event.newIncrement)
                }
            }
            is ProfileEvent.ChangeLanguage -> {
                viewModelScope.launch {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (event.newLanguage != null) {
                            preferences.setLanguage(event.newLanguage)
                        } else {
                            preferences.resetLanguage()
                        }
                    }
                }
            }
            is ProfileEvent.ExportDatabase -> {
                viewModelScope.launch {
                    _state.update { it.copy(isBackupLoading = true) }
                    val r = backupRepository.backupDb(event.fileUri)
                        .onSuccess {
                            preferences.setLastBackup(ZonedDateTime.now())
                            _state.update {
                                it.copy(
                                    isBackupLoading = false,
                                    backupOutcomeResId = R.string.backup_success
                                )
                            }
                        }
                        .onFailure { error ->
                            _state.update {
                                it.copy(
                                    isBackupLoading = false,
                                    backupOutcomeResId = R.string.backup_error
                                )
                            }
                        }
                    Log.d("ProfileViewModel", "ExportDatabase: $r")
                }
            }
            is ProfileEvent.ImportDatabase -> {
                viewModelScope.launch {
                    _state.update { it.copy(isBackupLoading = true) }
                    val r = backupRepository.restoreDb(event.fileUri)
                        .onSuccess {
                            _state.update {
                                it.copy(
                                    isBackupLoading = false,
                                    databaseRestored = true
                                )
                            }
                        }
                        .onFailure { error ->
                            _state.update {
                                it.copy(
                                    isBackupLoading = false,
                                    backupOutcomeResId = R.string.restore_error
                                )
                            }
                        }
                    Log.d("ProfileViewModel", "ImportDatabase: $r")
                }
            }
            is ProfileEvent.ExportPreferences -> {
                viewModelScope.launch {
                    _state.update { it.copy(isPreferencesBackupLoading = true) }
                    val r = backupRepository.backupPreferences(event.fileUri)
                        .onSuccess {
                            _state.update {
                                it.copy(
                                    backupOutcomeResId = R.string.backup_success,
                                    isPreferencesBackupLoading = false
                                )
                            }
                        }
                        .onFailure {
                            _state.update {
                                it.copy(
                                    backupOutcomeResId = R.string.backup_error,
                                    isPreferencesBackupLoading = false
                                )
                            }
                        }
                    Log.d("ProfileViewModel", "ExportPreferences: $r")
                }
            }
            is ProfileEvent.ImportPreferences -> {
                viewModelScope.launch {
                    _state.update { it.copy(isPreferencesBackupLoading = true) }
                    val r = backupRepository.restorePreferences(event.fileUri)
                            .onSuccess {
                                _state.update {
                                    it.copy(
                                        backupOutcomeResId = R.string.restore_success,
                                        isPreferencesBackupLoading = false
                                    )
                                }
                            }
                            .onFailure {
                                _state.update {
                                    it.copy(
                                        backupOutcomeResId = R.string.restore_error,
                                        isPreferencesBackupLoading = false
                                    )
                                }
                            }
                    Log.d("ProfileViewModel", "ImportPreferences: $r")
                }
            }
            is ProfileEvent.ToggleOnDeviceAi -> {
                viewModelScope.launch {
                    // the warning on the language was shown before turning it on
                    if (event.newValue) onDeviceAi.acceptLanguage()
                    preferences.setOnDeviceAi(event.newValue)
                    if (event.newValue) {
                        // fetch the model now, so it's ready when the next plan is generated
                        onDeviceAi.downloadModel()
                    }
                }
            }
            is ProfileEvent.SetOnDeviceAiPersonality -> {
                viewModelScope.launch {
                    preferences.setOnDeviceAiPersonality(event.newValue)
                }
            }
            is ProfileEvent.ToggleSuggestRepsWeight -> {
                viewModelScope.launch {
                    preferences.setSuggestRepsWeight(event.newValue)
                }
            }
            is ProfileEvent.ToggleSuggestWorkoutModifications -> {
                viewModelScope.launch {
                    preferences.setSuggestWorkoutModifications(event.newValue)
                }
            }
            is ProfileEvent.ToggleInRestHints -> {
                viewModelScope.launch {
                    preferences.setInRestHints(event.newValue)
                }
            }
            is ProfileEvent.ToggleTempoRomTracking -> {
                viewModelScope.launch {
                    preferences.setTempoRomTracking(event.newValue)
                }
            }
            is ProfileEvent.UpdateSmartRestParams -> {
                viewModelScope.launch {
                    preferences.setSmartRestParams(event.newValue)
                }
            }
            is ProfileEvent.ToggleDeveloperMode -> {
                viewModelScope.launch {
                    preferences.setDeveloperMode(event.newValue)
                }
            }
            is ProfileEvent.ToggleRecordSensorData -> {
                viewModelScope.launch {
                    preferences.setRecordSensorData(event.newValue)
                }
            }
            is ProfileEvent.ExportSensorRecordings -> {
                viewModelScope.launch {
                    _state.update { it.copy(isSensorRecordingsExportLoading = true) }
                    val result = sensorRecordingsRepository.exportZip(event.fileUri)
                    result.exceptionOrNull()?.let {
                        Log.e("ProfileViewModel", "Sensor recordings export failed", it)
                    }
                    _state.update {
                        it.copy(
                            isSensorRecordingsExportLoading = false,
                            backupOutcomeResId = if (result.isSuccess)
                                R.string.sensor_recordings_export_success
                            else
                                R.string.sensor_recordings_export_error
                        )
                    }
                }
            }
            is ProfileEvent.DeleteSensorRecordings -> {
                viewModelScope.launch {
                    sensorRecordingsRepository.deleteAll()
                }
            }
            is ProfileEvent.ToggleSmartRest -> {
                viewModelScope.launch {
                    preferences.setSmartRest(event.newValue)
                }
            }
            is ProfileEvent.ToggleWearKeepScreenOn -> {
                viewModelScope.launch {
                    preferences.setWearKeepScreenOn(event.newValue)
                }
            }
            is ProfileEvent.RestartAfterRestore -> {
                backupRepository.restartApp()
            }
            is ProfileEvent.ResetOutcomeMessage -> {
                _state.update { it.copy(backupOutcomeResId = null) }
            }
            is ProfileEvent.RefreshHealthConnectStatus -> {
                viewModelScope.launch {
                    refreshHealthConnectStatus()
                }
            }
            is ProfileEvent.HealthConnectPermissionsResult -> {
                viewModelScope.launch {
                    val wasConnected = state.value.hasHealthConnectPermissions
                    if (refreshHealthConnectStatus() && !wasConnected) {
                        maybeOfferHealthConnectBackfill()
                    }
                }
            }
            is ProfileEvent.SetHealthConnectWeightSync -> {
                viewModelScope.launch {
                    preferences.setHealthConnectWeightSync(event.enabled)
                    // turning it off needs no permission request, the result never comes then
                    if (!event.enabled) refreshHealthConnectStatus()
                }
            }
            is ProfileEvent.ConfirmHealthConnectBackfill -> {
                _state.update { it.copy(healthConnectBackfillOffer = null) }
                viewModelScope.launch {
                    exportPastWorkoutsToHealthConnect()
                }
            }
            is ProfileEvent.DismissHealthConnectBackfill -> {
                _state.update { it.copy(healthConnectBackfillOffer = null) }
            }
            is ProfileEvent.ResetHealthConnectBackfillOutcome -> {
                _state.update { it.copy(healthConnectBackfillOutcome = null) }
            }
        }
    }

    private suspend fun refreshHealthConnectStatus(): Boolean {
        val hasPermissions = healthConnectRepository.hasWorkoutPermissions()
        // weight sync stays off if the user asked for it but then denied every weight permission
        if (preferences.getHealthConnectWeightSync().first() &&
            !healthConnectRepository.hasSomeWeightPermissions()
        ) {
            preferences.setHealthConnectWeightSync(false)
        }
        _state.update {
            it.copy(
                hasHealthConnectPermissions = hasPermissions,
                hasSomeHealthConnectPermissions = healthConnectRepository.hasSomeWorkoutPermissions(),
                healthConnectWeightSync = healthConnectRepository.isWeightSyncActive(),
                    canImportPastWeights = healthConnectRepository.needsPastDataPermission()
            )
        }
        healthConnectRepository.importNewerWeight()
        return hasPermissions
    }

    private suspend fun getWorkoutsToExport() = repository.getWorkoutHistory().first()
        .filter { it.healthRecordId == null && it.startDate != null && it.durationSeconds > 0 }
        .sortedBy { it.startDate }

    // only offered the first time the user connects health connect
    private suspend fun maybeOfferHealthConnectBackfill() {
        if (preferences.getHealthConnectBackfillOffered().first()) return
        if (state.value.healthConnectBackfillProgress != null) return
        val toExport = getWorkoutsToExport().size
        if (toExport == 0) return
        preferences.setHealthConnectBackfillOffered(true)
        _state.update { it.copy(healthConnectBackfillOffer = toExport) }
    }

    private suspend fun exportPastWorkoutsToHealthConnect() {
        if (state.value.healthConnectBackfillProgress != null) return
        val workouts = getWorkoutsToExport()
        if (workouts.isEmpty()) return
        _state.update {
            it.copy(healthConnectBackfillProgress = HealthConnectBackfillProgress(0, workouts.size))
        }
        var exported = 0
        var failed = 0
        workouts.forEachIndexed { index, workout ->
            val programName = runCatching {
                repository.getProgram(workout.extProgramId).first().name
            }.getOrDefault("")
            val exerciseRecords = repository.getWorkoutExerciseRecordsAndInfo(workout.workoutId)
                .first()
                .distinct()
            healthConnectRepository.writeWorkout(workout, programName, exerciseRecords)
                .onSuccess { healthRecordId ->
                    repository.updateWorkoutRecordHealthId(workout.workoutId, healthRecordId)
                    exported++
                }
                .onFailure { failed++ }
            _state.update {
                it.copy(healthConnectBackfillProgress = HealthConnectBackfillProgress(index + 1, workouts.size))
            }
        }
        _state.update {
            it.copy(
                healthConnectBackfillProgress = null,
                healthConnectBackfillOutcome = HealthConnectBackfillOutcome(exported, failed)
            )
        }
    }
}
