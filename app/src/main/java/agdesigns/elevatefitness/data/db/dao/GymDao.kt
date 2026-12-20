package agdesigns.elevatefitness.data.db.dao

import agdesigns.elevatefitness.data.db.entity.Gym
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GymDao {

    @Query("SELECT * FROM gym ORDER BY name COLLATE NOCASE")
    fun getGyms(): Flow<List<Gym>>

    @Query("SELECT * FROM gym WHERE gymId = :gymId")
    fun getGym(gymId: Long): Flow<Gym?>

    @Insert
    suspend fun insert(gym: Gym): Long

    @Update
    suspend fun update(gym: Gym)

    @Query("DELETE FROM gym WHERE gymId = :gymId")
    suspend fun deleteGym(gymId: Long)

    @Query("UPDATE workoutrecord SET extGymId = NULL WHERE extGymId = :gymId")
    suspend fun untagWorkouts(gymId: Long)

    /** Removes the gym; its workouts are kept but no longer tagged. */
    @Transaction
    suspend fun delete(gymId: Long) {
        untagWorkouts(gymId)
        deleteGym(gymId)
    }

    @Query("UPDATE workoutrecord SET extGymId = :gymId WHERE workoutId = :workoutId")
    suspend fun setWorkoutGym(workoutId: Long, gymId: Long?)

    /** Gym of the most recent workout that has one, null if none. */
    @Query(
        "SELECT extGymId FROM workoutrecord " +
        "WHERE extGymId IS NOT NULL AND startDate != 0 " +
        "ORDER BY startDate DESC LIMIT 1"
    )
    suspend fun getLastUsedGymId(): Long?
}
