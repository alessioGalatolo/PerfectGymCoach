package agdesigns.elevatefitness.data.db.dao

import agdesigns.elevatefitness.data.db.entity.BodyWeight
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyWeightDao {

    /** Oldest first. */
    @Query("SELECT * FROM bodyweight WHERE hidden = 0 ORDER BY date")
    fun getHistory(): Flow<List<BodyWeight>>

    @Query("SELECT * FROM bodyweight WHERE hidden = 0 ORDER BY date DESC LIMIT 1")
    suspend fun getLatest(): BodyWeight?

    /** Also counts the hidden ones. */
    @Query("SELECT COUNT(*) FROM bodyweight")
    suspend fun count(): Int

    /** Replaces the weight with the same date, if any. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bodyWeight: BodyWeight)

    /** Skips the weights with the date of one that is already stored, hidden or not. Their id is -1. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNew(bodyWeights: List<BodyWeight>): List<Long>

    @Query("UPDATE bodyweight SET hidden = 1 WHERE bodyWeightId = :bodyWeightId")
    suspend fun hide(bodyWeightId: Long)
}
