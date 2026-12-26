package agdesigns.elevatefitness.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.ZonedDateTime

/**
 * A body weight of the user, entered in the app or read from Health Connect. The date is unique:
 * reading the same weight from Health Connect again does not add it twice.
 */
@Entity(indices = [Index("date", unique = true)])
data class BodyWeight(
    @PrimaryKey(autoGenerate = true) val bodyWeightId: Long = 0L,
    val date: ZonedDateTime,
    val weight: Float, // kg
    // deleted by the user. The row is kept, otherwise Health Connect would bring it back
    val hidden: Boolean = false,
)
