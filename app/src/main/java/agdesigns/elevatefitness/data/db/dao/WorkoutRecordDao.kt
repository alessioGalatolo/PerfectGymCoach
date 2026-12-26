package agdesigns.elevatefitness.data.db.dao

import agdesigns.elevatefitness.data.db.entity.WorkoutRecord
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordAndName
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordFinish
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordHealthId
import agdesigns.elevatefitness.data.db.entity.WorkoutRecordStart
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.ZonedDateTime

// Every column but heartRates, which holds a sample per second of workout: parsing it for a whole
// list of workouts is very slow. Use WorkoutRecordDao.getRecord if heart rates are needed.
private const val RECORD_COLUMNS_NO_HR =
    "workoutrecord.workoutId, workoutrecord.extProgramId, workoutrecord.startDate, " +
    "workoutrecord.intensity, workoutrecord.intensityPercent, workoutrecord.durationSeconds, " +
    "workoutrecord.volume, workoutrecord.activeTimeSeconds, workoutrecord.calories, " +
    "workoutrecord.workoutModifications, workoutrecord.healthRecordId, " +
    "workoutrecord.maxHeartRate, workoutrecord.avgHeartRate, workoutrecord.minHeartRate, " +
    "workoutrecord.watchOffsetSeconds, workoutrecord.extGymId"

@Dao
interface WorkoutRecordDao {

    /** heartRates are not loaded (always null). */
    @Query(
        "SELECT $RECORD_COLUMNS_NO_HR, workoutrecord.aiSummary FROM workoutrecord"
    )
    fun getRecords(): Flow<List<WorkoutRecord>>


    /** heartRates are not loaded (always null). */
    @Query(
        "SELECT $RECORD_COLUMNS_NO_HR, workoutrecord.aiSummary FROM workoutrecord " +
        "WHERE workoutrecord.extProgramId = :programId"
    )
    fun getRecordsByProgram(programId: Long): Flow<List<WorkoutRecord>>

    @Query(
        "SELECT * FROM workoutrecord WHERE workoutrecord.workoutId = :workoutId"
    )
    fun getRecord(workoutId: Long): Flow<WorkoutRecord?>


    @Query(
        "SELECT $RECORD_COLUMNS_NO_HR, `program`.name, `program`.extPlanId, `plan`.name AS planName, " +
        "gym.name AS gymName, " +
        // reps are stored comma-separated, one entry per set
        "(SELECT COALESCE(SUM(CASE WHEN reps = '' THEN 0 " +
        "ELSE LENGTH(reps) - LENGTH(REPLACE(reps, ',', '')) + 1 END), 0) " +
        "FROM exerciserecord WHERE exerciserecord.extWorkoutId = workoutrecord.workoutId) AS totalSets " +
        "FROM workoutrecord " +
        "LEFT JOIN `program` ON workoutrecord.extProgramId = `program`.programId " +
        "LEFT JOIN `plan` ON `program`.extPlanId = `plan`.planId " +
        "LEFT JOIN gym ON workoutrecord.extGymId = gym.gymId "
    )
    fun getRecordsAndName(): Flow<List<WorkoutRecordAndName>>

    /** heartRates are not loaded (always null). */
    @Query("""
    SELECT $RECORD_COLUMNS_NO_HR, workoutrecord.aiSummary FROM workoutrecord
    WHERE startDate >= :startDate AND startDate <= :endDate
""")
    fun getWorkoutsBetween(
        startDate: ZonedDateTime,
        endDate: ZonedDateTime
    ): Flow<List<WorkoutRecord>>

    @Query("SELECT COUNT(*) FROM workoutrecord WHERE extProgramId = :programId")
    suspend fun countByProgram(programId: Long): Int

    /** Most workouts done (and not abandoned early) for any of the programs of a plan. */
    @Query("""
        SELECT COALESCE(MAX(workouts), 0) FROM (
            SELECT COUNT(*) AS workouts FROM workoutrecord
            INNER JOIN `program` ON workoutrecord.extProgramId = `program`.programId
            WHERE `program`.extPlanId = :planId
                AND workoutrecord.startDate != 0
                AND workoutrecord.durationSeconds > :minDurationSeconds
            GROUP BY workoutrecord.extProgramId
        )
    """)
    suspend fun getMaxProgramCompletions(planId: Long, minDurationSeconds: Long): Int

    /** Volumes of the latest workouts of a plan, most recent first. */
    @Query("""
        SELECT workoutrecord.volume FROM workoutrecord
        INNER JOIN `program` ON workoutrecord.extProgramId = `program`.programId
        WHERE `program`.extPlanId = :planId
            AND workoutrecord.startDate != 0
            AND workoutrecord.durationSeconds > :minDurationSeconds
        ORDER BY workoutrecord.startDate DESC
        LIMIT :limit
    """)
    suspend fun getLatestVolumes(planId: Long, minDurationSeconds: Long, limit: Int): List<Double>

    @Insert
    suspend fun insert(workoutRecord: WorkoutRecord): Long

    @Update
    fun update(workoutRecord: WorkoutRecord)

    @Update(entity = WorkoutRecord::class)
    suspend fun updateStart(workoutRecordStart: WorkoutRecordStart)

    @Update(entity = WorkoutRecord::class)
    suspend fun updateFinish(workoutRecordFinish: WorkoutRecordFinish)

    @Update(entity = WorkoutRecord::class)
    suspend fun updateHealthId(workoutRecordHealthId: WorkoutRecordHealthId)

    @Query("UPDATE workoutrecord SET volume = :volume WHERE workoutId = :workoutId")
    suspend fun updateVolume(workoutId: Long, volume: Double)

    @Query("UPDATE workoutrecord SET aiSummary = :aiSummary WHERE workoutId = :workoutId")
    suspend fun updateAiSummary(workoutId: Long, aiSummary: String?)
}
