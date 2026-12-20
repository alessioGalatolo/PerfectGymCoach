package agdesigns.elevatefitness.data.db.entity

import agdesigns.elevatefitness.shared.Equipment
import android.os.Parcelable
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.parcelize.Parcelize

/**
 * A gym a workout can be tagged with. Weight suggestions only use the records of the same gym
 * (equipment differs between gyms), while the history still shows every record.
 * Increments are in the user's unit, like the global ones in the preferences.
 */
@Parcelize
@Entity
data class Gym(
    @PrimaryKey(autoGenerate = true) val gymId: Long = 0L,
    val name: String,
    // optional, used to auto select the gym when location permission is granted
    val latitude: Double? = null,
    val longitude: Double? = null,
    val incrementBodyweight: Float,
    val incrementBarbell: Float,
    val incrementDumbbell: Float,
    val incrementMachine: Float,
    val incrementCable: Float,
) : Parcelable {
    val hasLocation: Boolean
        get() = latitude != null && longitude != null

    fun incrementFor(equipment: Equipment): Float = when (equipment) {
        Equipment.BARBELL -> incrementBarbell
        Equipment.DUMBBELL -> incrementDumbbell
        Equipment.MACHINE -> incrementMachine
        Equipment.CABLES -> incrementCable
        else -> incrementBodyweight
    }
}
