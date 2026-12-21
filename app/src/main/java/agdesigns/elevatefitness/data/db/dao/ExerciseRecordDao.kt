package agdesigns.elevatefitness.data.db.dao

import agdesigns.elevatefitness.data.db.entity.ExerciseRecord
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndEquipment
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndInfo
import agdesigns.elevatefitness.data.db.entity.RepsAndMuscle
import agdesigns.elevatefitness.data.db.entity.UpdateExerciseRecordSetTypes
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.ZonedDateTime

// every column of ExerciseRecordAndEquipment but trackingResults, which is a (possibly large) JSON
private const val RECORD_AND_EQUIPMENT_COLUMNS =
    "exerciserecord.recordId, exerciserecord.extExerciseId, exerciserecord.extWorkoutId, " +
    "exerciserecord.extWorkoutExerciseId, exerciserecord.exerciseInWorkout, exerciserecord.date, " +
    "exerciserecord.reps, exerciserecord.weights, exerciserecord.tare, " +
    "exerciserecord.barbellTypeResKey, exerciserecord.variation, exerciserecord.variationResKey, " +
    "exerciserecord.rest, exerciserecord.overriddenDurationBased, exerciserecord.setTypes, " +
    "exercise.equipment, exercise.nameResKey, workoutrecord.extGymId AS gymId"

// joins needed by RECORD_AND_EQUIPMENT_COLUMNS
private const val RECORD_AND_EQUIPMENT_JOINS =
    "INNER JOIN exercise ON exerciserecord.extExerciseId = exercise.exerciseId " +
    "LEFT JOIN workoutrecord ON exerciserecord.extWorkoutId = workoutrecord.workoutId "

@Dao
interface ExerciseRecordDao {

    @Query("SELECT * FROM exerciserecord")
    fun getAll(): List<ExerciseRecord>

    @Update
    suspend fun update(exerciseRecord: ExerciseRecord)

    @Query(
        "SELECT * FROM exerciserecord " +
                "WHERE extWorkoutId = :workoutId")
    fun getByWorkout(workoutId: Long): Flow<List<ExerciseRecord>>

    @Query(
        "SELECT exerciserecord.*, exercise.name, exercise.nameResKey, exercise.image, exercise.imageResKey, exercise.equipment, exercise.userDefined, exercise.healthExerciseSegmentType, exercise.primaryMuscle " +
        "FROM exerciserecord " +
        "INNER JOIN exercise ON exerciserecord.extExerciseId = exercise.exerciseId " +
        "WHERE exerciserecord.extWorkoutId = :workoutId")
    fun getByWorkoutWithInfo(workoutId: Long): Flow<List<ExerciseRecordAndInfo>>

    @Query(
        "SELECT exerciserecord.reps, exercise.primaryMuscle " +
        "FROM exerciserecord " +
        "INNER JOIN workoutrecord ON exerciserecord.extWorkoutId = workoutrecord.workoutId " +
        "INNER JOIN exercise ON exerciserecord.extExerciseId = exercise.exerciseId " +
        "WHERE workoutrecord.extProgramId = :programId")
    suspend fun getRepsAndMuscleByProgram(programId: Long): List<RepsAndMuscle>

    @Query("SELECT DISTINCT extExerciseId FROM exerciserecord")
    suspend fun getPerformedExerciseIds(): List<Long>

    @Query(
        "DELETE FROM exerciserecord WHERE exerciserecord.extWorkoutId = :workoutId"
    )
    suspend fun deleteByWorkout(workoutId: Long)

    @Query(
        "DELETE FROM exerciserecord WHERE exerciserecord.recordId = :recordId"
    )
    suspend fun delete(recordId: Long)

    @Query(
        "SELECT * FROM exerciserecord " +
        "WHERE extExerciseId = :exerciseId")
    fun getRecords(exerciseId: Long): Flow<List<ExerciseRecord>>

    @Query(
        "SELECT * FROM exerciserecord " +
        "WHERE extExerciseId IN (:exerciseIds)")
    fun getRecords(exerciseIds: List<Long>): Flow<List<ExerciseRecord>>

    /**
     * trackingResults are only loaded for the records of [trackingWorkoutId], they are empty for
     * any other workout: do not write those records back to the db.
     */
    @Query(
        "SELECT $RECORD_AND_EQUIPMENT_COLUMNS, " +
                "CASE WHEN exerciserecord.extWorkoutId = :trackingWorkoutId " +
                "THEN exerciserecord.trackingResults ELSE '' END AS trackingResults " +
                "FROM exerciserecord " +
                RECORD_AND_EQUIPMENT_JOINS +
                "WHERE exerciserecord.extExerciseId IN (:exerciseIds)")
    fun getRecordsWithEquipment(
        exerciseIds: List<Long>,
        trackingWorkoutId: Long
    ): Flow<List<ExerciseRecordAndEquipment>>

    /** trackingResults are not loaded (always empty): do not write these records back to the db. */
    @Query(
        "SELECT $RECORD_AND_EQUIPMENT_COLUMNS, '' AS trackingResults " +
                "FROM exerciserecord " +
                RECORD_AND_EQUIPMENT_JOINS +
                "WHERE exerciserecord.extExerciseId = :exerciseId")
    fun getRecordsWithEquipment(exerciseId: Long): Flow<List<ExerciseRecordAndEquipment>>


    /** trackingResults are not loaded (always empty): do not write these records back to the db. */
    @Query(
        "SELECT $RECORD_AND_EQUIPMENT_COLUMNS, '' AS trackingResults " +
        "FROM exerciserecord " +
        RECORD_AND_EQUIPMENT_JOINS)
    fun getAllRecordsWithEquipment(): Flow<List<ExerciseRecordAndEquipment>>

    @Query(
        """
        SELECT * FROM exerciserecord
        WHERE date >= :startDate AND date <= :endDate"""
    )
    fun getRecordsInRange(startDate: ZonedDateTime, endDate: ZonedDateTime): Flow<List<ExerciseRecord>>

    @Update(entity = ExerciseRecord::class)
    suspend fun updateSetTypes(update: UpdateExerciseRecordSetTypes)

    @Insert(onConflict = OnConflictStrategy.Companion.REPLACE)
    suspend fun insert(plan: ExerciseRecord): Long

}