package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.shared.SmartRestParams
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.Sex
import agdesigns.elevatefitness.data.db.entity.Theme
import agdesigns.elevatefitness.utils.getLocalizedString
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton


@Singleton
class PreferenceRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @param:ApplicationContext private val context: Context
) {
    // dataStore.data emits on every edit of any preference: only notify collectors of this one if
    // its value actually changed
    private fun <T> preferenceFlow(read: (Preferences) -> T): Flow<T> =
        dataStore.data.map { read(it) }.distinctUntilChanged()

    /*
     * DATA STORE (SETTINGS)
     */
    fun getCurrentPlan(): Flow<Long?> = preferenceFlow { it[PrefKeys.currentPlan] }

    suspend fun setCurrentPlanIfNone(planId: Long, overrideValue: Boolean){
        dataStore.edit {
            if (it[PrefKeys.currentPlan] == null || overrideValue){
                it[PrefKeys.currentPlan] = planId
            }
        }

    }


    fun getUserWeight(): Flow<Float> = preferenceFlow {
        it[PrefKeys.userWeight] ?: 60f
    }

    suspend fun setUserWeight(newWeight: Float) {
        setWeightRecordDate(ZonedDateTime.now())
        dataStore.edit {
            it[PrefKeys.userWeight] = newWeight
        }
    }

    fun getWeightRecordDate(): Flow<ZonedDateTime> = preferenceFlow {
        it[PrefKeys.userWeightRecord]?.let {
            ZonedDateTime.ofInstant(
                Instant.ofEpochSecond(it),
                ZoneId.systemDefault()
            )
        } ?: ZonedDateTime.of(
            2000,
            1,
            1,
            0,
            0,
            0,
            0,
            ZoneId.systemDefault()
        )
    }

    suspend fun setWeightRecordDate(newDate: ZonedDateTime) = dataStore.edit {
        it[PrefKeys.userWeightRecord] = newDate.toEpochSecond()
    }


    fun getUserHeight(): Flow<Float> = preferenceFlow {
        it[PrefKeys.userHeight] ?: 170f
    }

    suspend fun setUserHeight(newHeight: Float) = dataStore.edit {
        it[PrefKeys.userHeight] = newHeight
    }


    @Deprecated("Use getUserBirthday instead")
    fun getUserYear(): Flow<Int> = preferenceFlow {
        it[PrefKeys.userAgeYear] ?: 2000
    }

    @Deprecated("Use setUserBirthday instead")
    suspend fun setUserYear(newYear: Int) = dataStore.edit {
        it[PrefKeys.userAgeYear] = newYear
    }

    fun getUserBirthday(): Flow<ZonedDateTime> = preferenceFlow {
        it[PrefKeys.userBirthday]?.let {
            ZonedDateTime.ofInstant(
                Instant.ofEpochSecond(it),
                ZoneId.systemDefault()
            )
        } ?: ZonedDateTime.of(
        it[PrefKeys.userAgeYear] ?: 2000, // year
            1, // month
            1, // day
            0, // hour
            0, // minute
            0, // second
            0, // nanoOfSecond
            ZoneId.systemDefault() // zone
        )
    }

    suspend fun setUserBirthday(newBirthday: ZonedDateTime) = dataStore.edit {
        it[PrefKeys.userBirthday] = newBirthday.toEpochSecond()
    }


    fun getUserSex(): Flow<Sex> = preferenceFlow {
        Sex.fromResKey(it[PrefKeys.userSex])
    }

    suspend fun setUserSex(newSex: Sex) = dataStore.edit {
        it[PrefKeys.userSex] = newSex.nameResKey
    }

    fun getTheme(): Flow<Theme> = preferenceFlow {
        Theme.fromResKey(it[PrefKeys.theme])
    }

    suspend fun setTheme(newTheme: Theme) = dataStore.edit {
        it[PrefKeys.theme] = newTheme.nameResKey
    }


    fun getUserName(): Flow<String> = preferenceFlow {
        it[PrefKeys.userName] ?: ""
    }

    suspend fun setUserName(newName: String) = dataStore.edit {
        it[PrefKeys.userName] = newName
    }


    fun getDontWantNotificationAccess(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.dontWantNotificationAccess] ?: false
    }

    suspend fun setDontWantNotificationAccess(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.dontWantNotificationAccess] = newValue
    }



    fun getDontWantOngoingWorkoutNotification(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.dontWantOngoingWorkoutNotification] ?: false
    }

    suspend fun setDontWantOngoingWorkoutNotification(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.dontWantOngoingWorkoutNotification] = newValue
    }


    fun getImperialSystem(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.imperialSystem] ?: false
    }

    suspend fun setImperialSystem(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.imperialSystem] = newValue
    }


    fun getBodyweightIncrement(): Flow<Float> = preferenceFlow {
        it[PrefKeys.incrementBodyweight] ?: 2.5f
    }

    suspend fun setBodyweightIncrement(newValue: Float) = dataStore.edit {
        it[PrefKeys.incrementBodyweight] = newValue
    }


    fun getBarbellIncrement(): Flow<Float> = preferenceFlow {
        it[PrefKeys.incrementBarbell] ?: 2.5f
    }

    suspend fun setBarbellIncrement(newValue: Float) = dataStore.edit {
        it[PrefKeys.incrementBarbell] = newValue
    }



    fun getDumbbellIncrement(): Flow<Float> = preferenceFlow { it[PrefKeys.incrementDumbbell] ?: 2f }

    suspend fun setDumbbellIncrement(newValue: Float) = dataStore.edit { it[PrefKeys.incrementDumbbell] = newValue }

    fun getMachineIncrement(): Flow<Float> = preferenceFlow { it[PrefKeys.incrementMachine] ?: 5f }

    suspend fun setMachineIncrement(newValue: Float) = dataStore.edit { it[PrefKeys.incrementMachine] = newValue }

    fun getCableIncrement(): Flow<Float> = preferenceFlow { it[PrefKeys.incrementCable] ?: 2.5f }

    suspend fun setCableIncrement(newValue: Float) = dataStore.edit { it[PrefKeys.incrementCable] = newValue }


    fun getCurrentWorkout(): Flow<Long?> = preferenceFlow { it[PrefKeys.currentWorkout] }

    suspend fun setCurrentWorkout(newValue: Long?) = dataStore.edit {
        if (newValue == null)
            it.remove(PrefKeys.currentWorkout)
        else
            it[PrefKeys.currentWorkout] = newValue
    }



    fun getLanguage(): Flow<String?> = preferenceFlow { it[PrefKeys.language] }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    suspend fun setLanguage(newValue: String) {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        localeManager.applicationLocales = LocaleList.forLanguageTags(newValue)
        dataStore.edit { it[PrefKeys.language] = newValue }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    suspend fun resetLanguage() {
        val localeManager = context.getSystemService(LocaleManager::class.java)
        localeManager.applicationLocales = LocaleList.getEmptyLocaleList()
        dataStore.edit { it.remove(PrefKeys.language) }
    }

    // whether the user was told what map tiles reveal to the map server (shown before the first map)
    fun getMapNoticeAccepted(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.mapNoticeAccepted] ?: false
    }

    suspend fun setMapNoticeAccepted(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.mapNoticeAccepted] = newValue
    }

    fun getLockHorizontalScroll(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.lockHorizontalScroll] ?: false
    }

    suspend fun setLockHorizontalScroll(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.lockHorizontalScroll] = newValue
    }

    fun getAutoOpenWear(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.autoOpenWear] ?: true
    }

    suspend fun setAutoOpenWear(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.autoOpenWear] = newValue
    }

    fun getCrashReporting(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.crashReporting] ?: true
    }

    suspend fun setCrashReporting(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.crashReporting] = newValue
    }

    /** Last time plans and workouts were backed up, null if never (or before this was stored) */
    fun getLastBackup(): Flow<ZonedDateTime?> = preferenceFlow {
        it[PrefKeys.lastBackup]?.let { seconds ->
            ZonedDateTime.ofInstant(Instant.ofEpochSecond(seconds), ZoneId.systemDefault())
        }
    }

    suspend fun setLastBackup(date: ZonedDateTime) = dataStore.edit {
        it[PrefKeys.lastBackup] = date.toEpochSecond()
    }

    /** null if automatic backups are off. Change it through [AutoBackupRepository]. */
    fun getAutoBackup(): Flow<AutoBackupSettings?> = preferenceFlow { prefs ->
        prefs[PrefKeys.autoBackupFolder]?.let { folder ->
            AutoBackupSettings(
                folder = folder,
                interval = AutoBackupInterval.entries.find { it.name == prefs[PrefKeys.autoBackupInterval] }
                    ?: DEFAULT_AUTO_BACKUP_INTERVAL,
                lastFailed = prefs[PrefKeys.autoBackupFailed] ?: false
            )
        }
    }

    suspend fun setAutoBackupFolder(folder: String) = dataStore.edit {
        it[PrefKeys.autoBackupFolder] = folder
    }

    suspend fun setAutoBackupInterval(interval: AutoBackupInterval) = dataStore.edit {
        it[PrefKeys.autoBackupInterval] = interval.name
    }

    suspend fun setAutoBackupFailed(failed: Boolean) = dataStore.edit {
        it[PrefKeys.autoBackupFailed] = failed
    }

    suspend fun clearAutoBackup() = dataStore.edit {
        PrefKeys.autoBackupKeys.forEach { key -> it.remove(key) }
    }

    fun getHealthConnectBackfillOffered(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.healthConnectBackfillOffered] ?: false
    }

    suspend fun setHealthConnectBackfillOffered(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.healthConnectBackfillOffered] = newValue
    }

    // whether the body weight is kept in sync with Health Connect, off unless the user turns it on
    fun getHealthConnectWeightSync(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.healthConnectWeightSync] ?: false
    }

    suspend fun setHealthConnectWeightSync(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.healthConnectWeightSync] = newValue
        // the user made a choice: no need to offer weight sync in home anymore
        it[PrefKeys.healthConnectWeightSyncOffered] = true
    }

    // whether weight sync was offered to who connected Health Connect before it existed
    fun getHealthConnectWeightSyncOffered(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.healthConnectWeightSyncOffered] ?: false
    }

    suspend fun setHealthConnectWeightSyncOffered() = dataStore.edit {
        it[PrefKeys.healthConnectWeightSyncOffered] = true
    }

    fun getSuggestRepsWeight(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.suggestRepsWeight] ?: true
    }

    suspend fun setSuggestRepsWeight(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.suggestRepsWeight] = newValue
    }

    fun getSuggestWorkoutModifications(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.suggestWorkoutModifications] ?: true
    }

    suspend fun setSuggestWorkoutModifications(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.suggestWorkoutModifications] = newValue
    }

    fun getInRestHints(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.inRestHints] ?: true
    }

    suspend fun setInRestHints(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.inRestHints] = newValue
    }

    fun getTempoRomTracking(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.tempoRomTracking] ?: false
    }

    suspend fun setTempoRomTracking(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.tempoRomTracking] = newValue
    }

    fun getDeveloperMode(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.developerMode] ?: false
    }

    suspend fun setDeveloperMode(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.developerMode] = newValue
    }

    fun getRecordSensorData(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.recordSensorData] ?: false
    }

    suspend fun setRecordSensorData(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.recordSensorData] = newValue
    }

    fun getSmartRest(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.smartRest] ?: false
    }

    suspend fun setSmartRest(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.smartRest] = newValue
    }

    fun getSmartRestParams(): Flow<SmartRestParams> = preferenceFlow {
        val defaults = SmartRestParams()
        SmartRestParams(
            peakLookbackSecs = it[PrefKeys.smartRestPeakLookbackSecs] ?: defaults.peakLookbackSecs,
            smoothingWindowSecs = it[PrefKeys.smartRestSmoothingWindowSecs] ?: defaults.smoothingWindowSecs,
            recoveryFraction = it[PrefKeys.smartRestRecoveryFraction] ?: defaults.recoveryFraction,
            minTargetAboveBaseline = it[PrefKeys.smartRestMinTargetAboveBaseline] ?: defaults.minTargetAboveBaseline,
            baselinePercentile = it[PrefKeys.smartRestBaselinePercentile] ?: defaults.baselinePercentile,
            settleSecs = it[PrefKeys.smartRestSettleSecs] ?: defaults.settleSecs,
            minDropFromPeak = it[PrefKeys.smartRestMinDropFromPeak] ?: defaults.minDropFromPeak,
        )
    }

    suspend fun setSmartRestParams(newValue: SmartRestParams) = dataStore.edit {
        it[PrefKeys.smartRestPeakLookbackSecs] = newValue.peakLookbackSecs
        it[PrefKeys.smartRestSmoothingWindowSecs] = newValue.smoothingWindowSecs
        it[PrefKeys.smartRestRecoveryFraction] = newValue.recoveryFraction
        it[PrefKeys.smartRestMinTargetAboveBaseline] = newValue.minTargetAboveBaseline
        it[PrefKeys.smartRestBaselinePercentile] = newValue.baselinePercentile
        it[PrefKeys.smartRestSettleSecs] = newValue.settleSecs
        it[PrefKeys.smartRestMinDropFromPeak] = newValue.minDropFromPeak
    }

    fun getOnDeviceAi(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.onDeviceAi] ?: false
    }

    suspend fun setOnDeviceAi(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.onDeviceAi] = newValue
    }

    /** Languages (ISO codes) for which the user accepted that the AI coach works best in English. */
    fun getOnDeviceAiAcceptedLanguages(): Flow<Set<String>> = preferenceFlow {
        it[PrefKeys.onDeviceAiAcceptedLanguages].orEmpty().split(',').filter(String::isNotEmpty).toSet()
    }

    suspend fun acceptOnDeviceAiLanguage(language: String) = dataStore.edit {
        val accepted = it[PrefKeys.onDeviceAiAcceptedLanguages].orEmpty().split(',').filter(String::isNotEmpty)
        // a string and not a set, which the backups do not include
        it[PrefKeys.onDeviceAiAcceptedLanguages] = (accepted + language).distinct().joinToString(",")
    }

    /** Tone of the AI coach, from 0 (very encouraging) to [AI_PERSONALITY_MAX] (very critical). */
    fun getOnDeviceAiPersonality(): Flow<Int> = preferenceFlow {
        (it[PrefKeys.onDeviceAiPersonality] ?: AI_PERSONALITY_DEFAULT).coerceIn(0, AI_PERSONALITY_MAX)
    }

    suspend fun setOnDeviceAiPersonality(newValue: Int) = dataStore.edit {
        it[PrefKeys.onDeviceAiPersonality] = newValue.coerceIn(0, AI_PERSONALITY_MAX)
    }

    fun getWearKeepScreenOn(): Flow<Boolean> = preferenceFlow {
        it[PrefKeys.wearKeepScreenOn] ?: false
    }

    suspend fun setWearKeepScreenOn(newValue: Boolean) = dataStore.edit {
        it[PrefKeys.wearKeepScreenOn] = newValue
    }

    fun getExcludedPlanExercises(): Flow<Set<Long>> = preferenceFlow {
        val raw = it[PrefKeys.excludedPlanExercises] ?: ""
        raw.split(",").mapNotNull { s -> s.toLongOrNull() }.toSet()
    }

    suspend fun setExcludedPlanExercises(ids: Set<Long>) = dataStore.edit {
        it[PrefKeys.excludedPlanExercises] = ids.joinToString(",")
    }

    suspend fun addExcludedPlanExercise(id: Long) = dataStore.edit {
        val current = it[PrefKeys.excludedPlanExercises] ?: ""
        val ids = current.split(",").filter { it.isNotBlank() }.toMutableSet()
        ids.add(id.toString())
    }

    fun isDismissedPlanChangeReminder(planId: Long): Flow<Boolean> = preferenceFlow {
        val dismissedPlans = it[PrefKeys.dismissedPlanChangeReminders] ?: ""
        dismissedPlans.split(",").contains(planId.toString())
    }

    suspend fun dismissPlanChangeReminder(planId: Long) = dataStore.edit {
        val current = it[PrefKeys.dismissedPlanChangeReminders] ?: ""
        val dismissedPlans = current.split(",").filter { it.isNotBlank() }.toMutableSet()
        dismissedPlans.add(planId.toString())
        it[PrefKeys.dismissedPlanChangeReminders] = dismissedPlans.joinToString(",")
    }

    // last workout (per program) whose recurring modifications were already proposed as permanent
    fun getReviewedModificationsWorkout(programId: Long): Flow<Long?> = preferenceFlow {
        val reviewed = it[PrefKeys.reviewedModificationsWorkouts] ?: ""
        reviewed.split(",")
            .map { entry -> entry.split(":") }
            .find { entry -> entry.size == 2 && entry[0] == programId.toString() }
            ?.get(1)?.toLongOrNull()
    }

    suspend fun setReviewedModificationsWorkout(programId: Long, workoutId: Long) = dataStore.edit {
        val current = it[PrefKeys.reviewedModificationsWorkouts] ?: ""
        val reviewed = current.split(",")
            .filter { entry -> entry.isNotBlank() && !entry.startsWith("$programId:") }
            .toMutableList()
        reviewed.add("$programId:$workoutId")
        it[PrefKeys.reviewedModificationsWorkouts] = reviewed.joinToString(",")
    }
}

internal object PrefKeys {
    val dataStoreVersionKey = intPreferencesKey("Data store version")
    val currentPlan = longPreferencesKey("Current plan")
    val currentWorkout = longPreferencesKey("Current workout")
    val userWeight = floatPreferencesKey("User weight")
    val userWeightRecord = longPreferencesKey("User weight record")
    val userHeight = floatPreferencesKey("User height")
    val userSex = stringPreferencesKey("User sex")
    val theme = stringPreferencesKey("Theme")
    val userName = stringPreferencesKey("User name")
    val userAgeYear = intPreferencesKey("User age year")
    val userBirthday = longPreferencesKey("User birthday")
    val imperialSystem = booleanPreferencesKey("Imperial system user")
    val dontWantNotificationAccess = booleanPreferencesKey("Don't want notification access")
    val dontWantOngoingWorkoutNotification = booleanPreferencesKey("Don't want ongoing workout notification")
    val incrementBodyweight = floatPreferencesKey("Increment body weight")
    val incrementBarbell = floatPreferencesKey("Increment barbell")
    val incrementDumbbell = floatPreferencesKey("Increment dumbbell")
    val incrementMachine = floatPreferencesKey("Increment machine")
    val incrementCable = floatPreferencesKey("Increment cable")
    val language = stringPreferencesKey("Language")
    val lockHorizontalScroll = booleanPreferencesKey("Lock horizontal scroll")
    val mapNoticeAccepted = booleanPreferencesKey("Map notice accepted")
    val autoOpenWear = booleanPreferencesKey("Auto open wear")
    val crashReporting = booleanPreferencesKey("Crash reporting")
    val lastBackup = longPreferencesKey("Last backup")
    val autoBackupFolder = stringPreferencesKey("Auto backup folder")
    val autoBackupInterval = stringPreferencesKey("Auto backup interval")
    val autoBackupFailed = booleanPreferencesKey("Auto backup failed")
    // only make sense on this phone: not part of the exported preferences
    val autoBackupKeys: List<Preferences.Key<*>> = listOf(autoBackupFolder, autoBackupInterval, autoBackupFailed)
    val healthConnectBackfillOffered = booleanPreferencesKey("Health connect backfill offered")
    val healthConnectWeightSync = booleanPreferencesKey("Health connect weight sync")
    val healthConnectWeightSyncOffered = booleanPreferencesKey("Health connect weight sync offered")
    val dismissedPlanChangeReminders = stringPreferencesKey("Dismissed plan change reminders")
    val excludedPlanExercises = stringPreferencesKey("Plan generation excluded exercises")
    val suggestRepsWeight = booleanPreferencesKey("Suggest reps weight")
    val suggestWorkoutModifications = booleanPreferencesKey("Suggest workout modifications")
    val inRestHints = booleanPreferencesKey("In rest hints")
    val tempoRomTracking = booleanPreferencesKey("Tempo rom tracking")
    val smartRest = booleanPreferencesKey("Smart rest")
    val smartRestPeakLookbackSecs = longPreferencesKey("Smart rest peak lookback secs")
    val smartRestSmoothingWindowSecs = longPreferencesKey("Smart rest smoothing window secs")
    val smartRestRecoveryFraction = floatPreferencesKey("Smart rest recovery fraction")
    val smartRestMinTargetAboveBaseline = intPreferencesKey("Smart rest min target above baseline")
    val smartRestBaselinePercentile = floatPreferencesKey("Smart rest baseline percentile")
    val smartRestSettleSecs = longPreferencesKey("Smart rest settle secs")
    val smartRestMinDropFromPeak = intPreferencesKey("Smart rest min drop from peak")
    val developerMode = booleanPreferencesKey("Developer mode")
    val recordSensorData = booleanPreferencesKey("Record sensor data")
    val wearKeepScreenOn = booleanPreferencesKey("Wear keep screen on")
    val onDeviceAi = booleanPreferencesKey("On device AI")
    val onDeviceAiAcceptedLanguages = stringPreferencesKey("On device AI accepted languages")
    val onDeviceAiPersonality = intPreferencesKey("On device AI personality")
    val reviewedModificationsWorkouts = stringPreferencesKey("Reviewed modifications workouts")
}


// v0 -> v1 datastore migration
class V1PrefsMigration(
    private val context: Context
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val version = currentData[PrefKeys.dataStoreVersionKey] ?: 0
        return version < 1
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val out = currentData.toMutablePreferences()

        Log.d("V1PrefsMigration", "Migrating")
        // Map legacy userSex strings (from resources) to canonical enum names
        val currentUserSex = currentData[PrefKeys.userSex].orEmpty()
        Log.d("V1PrefsMigration", "currentUserSex=$currentUserSex")
        val sexEnumName = when (currentUserSex) {
            context.getLocalizedString(R.string.sexes_other, Locale.ENGLISH) -> Sex.OTHER.nameResKey
            context.getLocalizedString(R.string.sexes_male, Locale.ENGLISH) -> Sex.MALE.nameResKey
            context.getLocalizedString(R.string.sexes_female, Locale.ENGLISH) -> Sex.FEMALE.nameResKey
            else -> Sex.OTHER.nameResKey
        }
        Log.d("V1PrefsMigration", "sexEnumName=$sexEnumName")
        out[PrefKeys.userSex] = sexEnumName

        // Map legacy theme strings (from resources) to canonical enum names
        val currentTheme = currentData[PrefKeys.theme].orEmpty()
        Log.d("V1PrefsMigration", "currentTheme=$currentTheme")
        val themeEnumName = when (currentTheme) {
            context.getLocalizedString(R.string.themes_system, Locale.ENGLISH) -> Theme.SYSTEM.nameResKey
            context.getLocalizedString(R.string.themes_dark, Locale.ENGLISH) -> Theme.DARK.nameResKey
            context.getLocalizedString(R.string.themes_light, Locale.ENGLISH) -> Theme.LIGHT.nameResKey
            else -> Theme.SYSTEM.nameResKey
        }
        Log.d("V1PrefsMigration", "themeEnumName=$themeEnumName")
        out[PrefKeys.theme] = themeEnumName

        out[PrefKeys.dataStoreVersionKey] = 1
        return out
    }

    override suspend fun cleanUp() { /* no-op */ }
}

// see ExerciseDataMigrator
private const val LEGACY_DB_VERSION_KEY_NAME = "Current db version"

// move from context.dataStore to PreferenceDataStoreFactory
class V2PrefsMigration(
    private val context: Context
) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val version = currentData[PrefKeys.dataStoreVersionKey] ?: 0
        return version < 2
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val out = currentData.toMutablePreferences()

        val old = context.dataStore.data.first()
        // copy every pref set in the old store, the ones below only get a default on top
        val alreadySet = currentData.asMap().keys
        old.asMap().forEach { (key, value) ->
            // the old store is still used for the db data migration version, leave that there
            if (key !in alreadySet && key.name != LEGACY_DB_VERSION_KEY_NAME) {
                @Suppress("UNCHECKED_CAST")
                out[key as Preferences.Key<Any>] = value
            }
        }
        if (old[PrefKeys.currentPlan] != null) {
            out[PrefKeys.currentPlan] = old[PrefKeys.currentPlan]!!
        }
        if (old[PrefKeys.currentWorkout] != null) {
            out[PrefKeys.currentWorkout] = old[PrefKeys.currentWorkout]!!
        }
        out[PrefKeys.userWeight] = old[PrefKeys.userWeight] ?: 60f
        out[PrefKeys.userHeight] = old[PrefKeys.userHeight] ?: 170f
        out[PrefKeys.userSex] = old[PrefKeys.userSex] ?: Sex.OTHER.nameResKey
        out[PrefKeys.theme] = old[PrefKeys.theme] ?: Theme.SYSTEM.nameResKey
        out[PrefKeys.userName] = old[PrefKeys.userName] ?: ""
        out[PrefKeys.userAgeYear] = old[PrefKeys.userAgeYear] ?: 2000
        out[PrefKeys.imperialSystem] = old[PrefKeys.imperialSystem] ?: false
        out[PrefKeys.dontWantNotificationAccess] = old[PrefKeys.dontWantNotificationAccess] ?: false
        out[PrefKeys.incrementBodyweight] = old[PrefKeys.incrementBodyweight] ?: 2.5f
        out[PrefKeys.incrementBarbell] = old[PrefKeys.incrementBarbell] ?: 2.5f
        out[PrefKeys.incrementDumbbell] = old[PrefKeys.incrementDumbbell] ?: 2f
        out[PrefKeys.incrementMachine] = old[PrefKeys.incrementMachine] ?: 5f
        out[PrefKeys.incrementCable] = old[PrefKeys.incrementCable] ?: 2.5f

        out[PrefKeys.dataStoreVersionKey] = 2
        return out
    }

    override suspend fun cleanUp() { /* no-op */ }
}

/** Levels of the AI coach personality slider: 0 very encouraging, 2 balanced, 4 very critical. */
const val AI_PERSONALITY_MAX = 4
const val AI_PERSONALITY_DEFAULT = 2
