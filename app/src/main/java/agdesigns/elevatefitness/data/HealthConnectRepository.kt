package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.data.db.WorkoutDatabase
import agdesigns.elevatefitness.data.db.entity.BodyWeight
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.utils.getProgramDisplayName
import agdesigns.elevatefitness.utils.totalLoad
import android.content.Context
import agdesigns.elevatefitness.utils.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSegment
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata as HealthMetadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.Duration
import java.time.Instant as JavaInstant
import kotlin.math.max
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.AppScope
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.truncatedToSeconds

private fun zoneOffsetAt(time: JavaInstant): ZoneOffset = ZoneId.systemDefault().rules.getOffset(time)

@Inject
@SingleIn(AppScope::class)
class HealthConnectRepository(
    private val context: Context,
    private val preferences: PreferenceRepository,
    private val db: WorkoutDatabase
) {
    companion object {
        private const val MAX_KCAL = 1_000_000.0
    }

    val isAvailable: Boolean
        get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val healthConnectClient: HealthConnectClient by lazy {
        HealthConnectClient.getOrCreate(context)
    }

    // used when the permissions can't be read: a temporary error must not look like a disconnection
    @Volatile
    private var lastGranted: Set<String> = emptySet()

    private val importMutex = Mutex()

    private suspend fun grantedPermissions(): Set<String> {
        if (!isAvailable) return emptySet()
        return try {
            healthConnectClient.permissionController.getGrantedPermissions().also { lastGranted = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Could not read granted permissions", e)
            lastGranted
        }
    }

    private fun isPastDataSupported(): Boolean = try {
        isAvailable && healthConnectClient.features.getFeatureStatus(
            HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY
        ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    } catch (e: Exception) {
        Log.e("HealthConnectRepository", "Could not read the features of Health Connect", e)
        false
    }

    /** Read again every time: permissions can change at any moment from Health Connect. */
    suspend fun getStatus(): HealthConnectStatus = HealthConnectStatus(
        isAvailable = isAvailable,
        needsInstall = HealthConnectClient.getSdkStatus(context) ==
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED,
        granted = grantedPermissions(),
        weightSyncRequested = preferences.getHealthConnectWeightSync().first(),
        isPastDataSupported = isPastDataSupported()
    )

    /**
     * Turns weight sync on if Health Connect allows at least part of it, after the user asked for
     * it. Returns whether it is on.
     */
    suspend fun enableWeightSyncIfAllowed(): Boolean {
        val allowed = getStatus().canSyncWeight
        if (allowed) preferences.setHealthConnectWeightSync(true)
        return allowed
    }

    /**
     * Exports the parts of the workout that Health Connect allows. Returns the id of the session,
     * null if only the calories could be exported: the workout should then be exported again once
     * sessions are allowed (what is already there is replaced, not duplicated).
     */
    suspend fun writeWorkout(
        workoutRecord: WorkoutRecord,
        programName: String,
        exerciseRecords: List<ExerciseRecordAndInfo>
    ): Result<String?> {
        if (!isAvailable) {
            return Result.failure(IllegalStateException("Health Connect unavailable"))
        }
        val granted = grantedPermissions()
        val canExportSession = HealthConnectStatus.WRITE_SESSIONS in granted
        val canExportCalories = HealthConnectStatus.WRITE_CALORIES in granted
        if (!canExportSession && !canExportCalories) {
            return Result.failure(IllegalStateException("Health Connect permissions not granted"))
        }
        if (workoutRecord.startDate == null) {
            return Result.failure(IllegalStateException("Workout has no start date"))
        }
        if (workoutRecord.durationSeconds <= 0) {
            return Result.failure(IllegalStateException("Workout has no duration"))
        }
        Log.d("HealthConnectRepository", "Writing workout to Health Connect")
        val startTime = workoutRecord.startDate.toJavaInstant()
        val endTime = startTime.plusSeconds(workoutRecord.durationSeconds)
        val zoneOffset = zoneOffsetAt(startTime)
        return try {
            // the client id makes Health Connect replace the record if it is exported again. Ids of
            // workouts are not unique across installs, their start is
            fun metadata(type: String) = HealthMetadata.activelyRecorded(
                // heart rate data only comes from the watch: it was used during the workout
                device = Device(
                    type = if (workoutRecord.recordedWithWatch) Device.TYPE_WATCH else Device.TYPE_PHONE
                ),
                clientRecordId = "$type-${startTime.epochSecond}"
            )
            val title = programName.takeIf { it.isNotBlank() }
                ?.let { getProgramDisplayName(it, context) }
            val segments = buildSegments(startTime, endTime, exerciseRecords)
            val session = try {
                ExerciseSessionRecord(
                    startTime = startTime,
                    startZoneOffset = zoneOffset,
                    endTime = endTime,
                    endZoneOffset = zoneOffset,
                    exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
                    title = title,
                    metadata = metadata("session"),
                    segments = segments
                )
            } catch (e: IllegalArgumentException) {
                // segments are a nice-to-have, don't lose the whole workout because of them
                Log.w("HealthConnectRepository", "Invalid segments, exporting session without them", e)
                ExerciseSessionRecord(
                    startTime = startTime,
                    startZoneOffset = zoneOffset,
                    endTime = endTime,
                    endZoneOffset = zoneOffset,
                    exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
                    title = title,
                    metadata = metadata("session")
                )
            }
            val calories = workoutRecord.calories.toDouble()
                .takeIf { it.isFinite() }
                ?.coerceIn(0.0, MAX_KCAL)
                ?: 0.0
            val results = healthConnectClient.insertRecords(
                buildList<Record> {
                    // first: its id is the one that is returned
                    if (canExportSession) add(session)
                    if (canExportCalories) add(
                        ActiveCaloriesBurnedRecord(
                            startTime = startTime,
                            startZoneOffset = zoneOffset,
                            endTime = endTime,
                            endZoneOffset = zoneOffset,
                            energy = Energy.kilocalories(calories),
                            metadata = metadata("calories")
                        )
                    )
                }
            )
            val firstId = results.recordIdsList.firstOrNull()
            when {
                firstId == null ->
                    Result.failure(IllegalStateException("Health Connect returned no record id"))
                canExportSession -> Result.success(firstId)
                else -> Result.success(null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Error writing workout to Health Connect", e)
            Result.failure(e)
        }
    }

    /**
     * Splits the session into one segment per set. Each exercise spans from its record date to the
     * start of the following exercise (or the end of the session), divided equally among its sets.
     * Everything is clamped to the session range and empty segments are dropped, so the result
     * always satisfies Health Connect's validation (no overlaps, within the session).
     */
    private fun buildSegments(
        sessionStart: JavaInstant,
        sessionEnd: JavaInstant,
        exerciseRecords: List<ExerciseRecordAndInfo>
    ): List<ExerciseSegment> = buildList {
        val records = exerciseRecords
            .filter { it.reps.isNotEmpty() }
            .sortedBy { it.date }
        records.forEachIndexed { i, record ->
            val exStart = maxOf(record.date.toJavaInstant(), sessionStart)
            val exEnd = minOf(
                records.getOrNull(i + 1)?.date?.toJavaInstant() ?: sessionEnd,
                sessionEnd
            )
            val millisPerSet = Duration.between(exStart, exEnd).toMillis() / record.reps.size
            if (millisPerSet <= 0) return@forEachIndexed
            record.reps.forEachIndexed { index, reps ->
                val segmentStart = exStart.plusMillis(index * millisPerSet)
                add(
                    ExerciseSegment(
                        startTime = segmentStart,
                        endTime = segmentStart.plusMillis(millisPerSet),
                        segmentType = record.healthExerciseSegmentType,
                        repetitions = max(0, reps),
                        weight = record.weights.getOrNull(index)?.let {
                            // weights are stored per side and without tare (e.g., the bar),
                            // export the total load. For bodyweight exercises the tare is the
                            // user's weight, only export the added weight.
                            // This needs to be non-negative but we allow that
                            val load = totalLoad(
                                it, record.tare, record.equipment, record.nameResKey,
                                includeBodyweight = false
                            )
                            Mass.kilograms(max(0.0, load.toDouble()))
                        },
                        setIndex = index
                    )
                )
            }
        }
    }

    /** Weights in Health Connect, null if they can't be read or weight sync is off. */
    private suspend fun readWeights(): List<WeightRecord>? {
        if (!preferences.getHealthConnectWeightSync().first()) return null
        if (HealthConnectStatus.READ_WEIGHT !in grantedPermissions()) return null
        return try {
            buildList {
                var pageToken: String? = null
                do {
                    val response = healthConnectClient.readRecords(
                        ReadRecordsRequest<WeightRecord>(
                            TimeRangeFilter.before(JavaInstant.now()),
                            pageToken = pageToken
                        )
                    )
                    addAll(response.records)
                    pageToken = response.pageToken?.ifEmpty { null }
                } while (pageToken != null)
            }
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Error reading weights from Health Connect", e)
            null
        }
    }

    /**
     * Saves a weight (in kg) the user entered at [time], if weight sync is on. Pass the same time
     * stored with the weight, so that reading it back is not taken for a newer weight.
     */
    suspend fun writeWeight(weight: Double, time: Instant): Result<Unit> {
        if (!preferences.getHealthConnectWeightSync().first()) return Result.success(Unit)
        if (HealthConnectStatus.WRITE_WEIGHT !in grantedPermissions()) return Result.success(Unit)
        if (!weight.isFinite() || weight <= 0.0) {
            return Result.failure(IllegalArgumentException("Invalid weight $weight"))
        }
        return try {
            healthConnectClient.insertRecords(
                listOf(
                    WeightRecord(
                        time = time.toJavaInstant(),
                        zoneOffset = zoneOffsetAt(time.toJavaInstant()),
                        // Health Connect only accepts up to 1000 kg
                        weight = Mass.kilograms(weight.coerceAtMost(1000.0)),
                        metadata = HealthMetadata.manualEntry()
                    )
                )
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Error writing weight to Health Connect", e)
            Result.failure(e)
        }
    }

    /** Stores a weight (in kg) entered by the user and sends it to Health Connect if synced. */
    suspend fun updateUserWeight(weight: Float) {
        startWeightHistory()
        // seconds, as stored in the preferences
        val now = Clock.System.now().truncatedToSeconds()
        setCurrentWeight(weight, now)
        db.bodyWeightDao.insert(BodyWeight(date = now, weight = weight))
        writeWeight(weight.toDouble(), now)
    }

    private suspend fun setCurrentWeight(weight: Float, date: Instant) {
        preferences.setUserWeight(weight)
        preferences.setWeightRecordDate(date)
    }

    /** The history starts from the weight entered before it was kept, if there is one. */
    suspend fun startWeightHistory() {
        if (db.bodyWeightDao.count() > 0) return
        val date = preferences.getWeightRecordDate().first()
        // the date when the weight was never set
        if (date.toLocalDate().year <= 2000) return
        db.bodyWeightDao.insertNew(
            listOf(BodyWeight(date = date, weight = preferences.getUserWeight().first()))
        )
    }

    /**
     * Removes a weight from the history (not from Health Connect). If it is the latest one, the
     * user's weight goes back to the one before it.
     */
    suspend fun deleteWeight(bodyWeightId: Long) {
        val wasLatest = db.bodyWeightDao.getLatest()?.bodyWeightId == bodyWeightId
        db.bodyWeightDao.hide(bodyWeightId)
        if (wasLatest) db.bodyWeightDao.getLatest()?.let { setCurrentWeight(it.weight, it.date) }
    }

    /**
     * Adds the weights of Health Connect to the history, the latest one becomes the user's weight.
     * Returns how many were added, null if they can't be read.
     */
    suspend fun importNewerWeight(): Int? = importMutex.withLock {
        startWeightHistory()
        val weights = readWeights() ?: return@withLock null
        val added = db.bodyWeightDao.insertNew(weights.map {
            BodyWeight(
                date = it.time.toKotlinInstant(),
                weight = it.weight.inKilograms.toFloat()
            )
        }).count { it != -1L }
        // not from the weights just read: the user may have deleted the latest one
        val latest = db.bodyWeightDao.getLatest() ?: return@withLock added
        // the stored date has no fraction of a second
        if (latest.date.truncatedToSeconds() > preferences.getWeightRecordDate().first()) {
            Log.d("HealthConnectRepository", "importNewerWeight: new weight")
            setCurrentWeight(latest.weight, latest.date)
        }
        added
    }
}
