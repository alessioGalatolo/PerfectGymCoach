package agdesigns.elevatefitness.data

import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.getProgramDisplayName
import agdesigns.elevatefitness.utils.totalLoad
import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

@Singleton
class HealthConnectRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: PreferenceRepository
) {
    companion object {
        // needed to export workouts, "connected" means these are granted
        val REQUIRED_PERMISSIONS = setOf(
            HealthPermission.getWritePermission(ExerciseSessionRecord::class),
            HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        )
        private val READ_WEIGHT = HealthPermission.getReadPermission(WeightRecord::class)
        private val WRITE_WEIGHT = HealthPermission.getWritePermission(WeightRecord::class)
        // optional, to keep the body weight in sync. Either one can be granted on its own
        val WEIGHT_PERMISSIONS = setOf(READ_WEIGHT, WRITE_WEIGHT)
        private const val MAX_KCAL = 1_000_000.0
    }

    val isAvailable: Boolean
        get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val healthConnectClient: HealthConnectClient by lazy {
        HealthConnectClient.getOrCreate(context)
    }

    val requiredPermissions get() = REQUIRED_PERMISSIONS

    private suspend fun grantedPermissions(): Set<String> =
        if (!isAvailable) emptySet()
        else try {
            healthConnectClient.permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Could not read granted permissions", e)
            emptySet()
        }

    /** Whether workouts can be exported, the weight permissions are optional. */
    suspend fun hasWorkoutPermissions(): Boolean =
        grantedPermissions().containsAll(REQUIRED_PERMISSIONS)

    /** Some, but maybe not all, of the permissions needed to export workouts were granted. */
    suspend fun hasSomeWorkoutPermissions(): Boolean =
        grantedPermissions().any { it in REQUIRED_PERMISSIONS }

    suspend fun hasSomeWeightPermissions(): Boolean =
        grantedPermissions().any { it in WEIGHT_PERMISSIONS }

    /** Weight sync was turned on by the user and Health Connect allows at least part of it. */
    suspend fun isWeightSyncActive(): Boolean =
        preferences.getHealthConnectWeightSync().first() && hasSomeWeightPermissions()


    suspend fun writeWorkout(
        workoutRecord: WorkoutRecord,
        programName: String,
        exerciseRecords: List<ExerciseRecordAndInfo>
    ): Result<String> {
        if (!isAvailable) {
            return Result.failure(IllegalStateException("Health Connect unavailable"))
        }
        if (workoutRecord.startDate == null) {
            return Result.failure(IllegalStateException("Workout has no start date"))
        }
        if (workoutRecord.durationSeconds <= 0) {
            return Result.failure(IllegalStateException("Workout has no duration"))
        }
        Log.d("HealthConnectRepository", "Writing workout to Health Connect")
        val startTime = workoutRecord.startDate.toInstant()
        val endTime = startTime.plusSeconds(workoutRecord.durationSeconds)
        val zoneOffset = workoutRecord.startDate.offset
        return try {
            val metadata = HealthMetadata.activelyRecorded(
                // heart rate data only comes from the watch: it was used during the workout
                device = Device(
                    type = if (workoutRecord.recordedWithWatch) Device.TYPE_WATCH else Device.TYPE_PHONE
                )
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
                    metadata = metadata,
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
                    metadata = metadata
                )
            }
            val calories = workoutRecord.calories.toDouble()
                .takeIf { it.isFinite() }
                ?.coerceIn(0.0, MAX_KCAL)
                ?: 0.0
            val results = healthConnectClient.insertRecords(
                listOf<Record>(
                    session,
                    ActiveCaloriesBurnedRecord(
                        startTime = startTime,
                        startZoneOffset = zoneOffset,
                        endTime = endTime,
                        endZoneOffset = zoneOffset,
                        energy = Energy.kilocalories(calories),
                        metadata = metadata
                    )
                )
            )
            results.recordIdsList.firstOrNull()?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Health Connect returned no record id"))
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
        sessionStart: Instant,
        sessionEnd: Instant,
        exerciseRecords: List<ExerciseRecordAndInfo>
    ): List<ExerciseSegment> = buildList {
        val records = exerciseRecords
            .filter { it.reps.isNotEmpty() }
            .sortedBy { it.date }
        records.forEachIndexed { i, record ->
            val exStart = maxOf(record.date.toInstant(), sessionStart)
            val exEnd = minOf(
                records.getOrNull(i + 1)?.date?.toInstant() ?: sessionEnd,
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

    /** Latest weight in Health Connect, null if there is none or weight sync is off. */
    suspend fun getWeight(): WeightRecord? {
        if (!preferences.getHealthConnectWeightSync().first()) return null
        if (READ_WEIGHT !in grantedPermissions()) return null
        return try {
            healthConnectClient.readRecords(
                ReadRecordsRequest<WeightRecord>(
                    TimeRangeFilter.before(Instant.now()),
                    ascendingOrder = false,
                    pageSize = 1
                )
            ).records.firstOrNull()
        } catch (e: Exception) {
            Log.e("HealthConnectRepository", "Error reading weight from Health Connect", e)
            null
        }
    }

    /**
     * Saves a weight (in kg) the user entered at [time], if weight sync is on. Pass the same time
     * stored with the weight, so that reading it back is not taken for a newer weight.
     */
    suspend fun writeWeight(weight: Double, time: ZonedDateTime): Result<Unit> {
        if (!preferences.getHealthConnectWeightSync().first()) return Result.success(Unit)
        if (WRITE_WEIGHT !in grantedPermissions()) return Result.success(Unit)
        if (!weight.isFinite() || weight <= 0.0) {
            return Result.failure(IllegalArgumentException("Invalid weight $weight"))
        }
        return try {
            healthConnectClient.insertRecords(
                listOf(
                    WeightRecord(
                        time = time.toInstant(),
                        zoneOffset = time.offset,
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
        // seconds, as stored in the preferences
        val now = ZonedDateTime.now().withNano(0)
        preferences.setUserWeight(weight)
        preferences.setWeightRecordDate(now)
        writeWeight(weight.toDouble(), now)
    }

    /** Takes the latest weight from Health Connect if it is newer than the one stored. */
    suspend fun importNewerWeight() {
        val weight = getWeight() ?: return
        val ourDate = preferences.getWeightRecordDate().first()
        if (weight.time.isAfter(ourDate.toInstant())) {
            Log.d("HealthConnectRepository", "importNewerWeight: new weight")
            preferences.setUserWeight(weight.weight.inKilograms.toFloat())
            preferences.setWeightRecordDate(ZonedDateTime.ofInstant(weight.time, weight.zoneOffset ?: ZoneOffset.UTC))
        }
    }
}
