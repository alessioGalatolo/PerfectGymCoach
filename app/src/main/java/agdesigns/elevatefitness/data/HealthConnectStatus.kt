package agdesigns.elevatefitness.data

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.WeightRecord

/**
 * What Health Connect allows right now. Every permission is optional and works on its own: users
 * can grant any combination of them, also from the settings of Health Connect.
 */
data class HealthConnectStatus(
    val isAvailable: Boolean = false,
    // Android 13 and lower: Health Connect is an app, which is missing or too old
    val needsInstall: Boolean = false,
    val granted: Set<String> = emptySet(),
    // the user turned weight sync on, Health Connect may still not allow it
    val weightSyncRequested: Boolean = false,
    // older versions of Health Connect do not have the permission to read past data
    val isPastDataSupported: Boolean = false,
) {
    val canExportSessions: Boolean get() = WRITE_SESSIONS in granted
    val canExportCalories: Boolean get() = WRITE_CALORIES in granted
    /** At least a part of the workouts can be exported. */
    val canExportWorkouts: Boolean get() = canExportSessions || canExportCalories

    val canReadWeight: Boolean get() = READ_WEIGHT in granted
    val canWriteWeight: Boolean get() = WRITE_WEIGHT in granted
    /** At least one direction of the weight sync is allowed. */
    val canSyncWeight: Boolean get() = canReadWeight || canWriteWeight
    val isWeightSyncActive: Boolean get() = weightSyncRequested && canSyncWeight

    val isConnected: Boolean get() = canExportWorkouts || canSyncWeight

    /** Weights are read from Health Connect, but the older ones need one more permission. */
    val needsPastDataPermission: Boolean
        get() = isPastDataSupported && isWeightSyncActive && canReadWeight && READ_PAST_DATA !in granted

    /** The permission to read past data, empty if Health Connect does not have it. */
    val pastDataPermissions: Set<String>
        get() = if (isPastDataSupported) setOf(READ_PAST_DATA) else emptySet()

    companion object {
        val WRITE_SESSIONS = HealthPermission.getWritePermission(ExerciseSessionRecord::class)
        val WRITE_CALORIES = HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)
        val READ_WEIGHT = HealthPermission.getReadPermission(WeightRecord::class)
        val WRITE_WEIGHT = HealthPermission.getWritePermission(WeightRecord::class)
        // without it only the data from 30 days before the first permission can be read
        const val READ_PAST_DATA = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY

        val WEIGHT_PERMISSIONS = setOf(READ_WEIGHT, WRITE_WEIGHT)
    }
}
