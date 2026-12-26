package agdesigns.elevatefitness.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every permission is optional: any combination has to work. */
class HealthConnectStatusTest {
    private fun status(vararg granted: String, sync: Boolean = false, pastData: Boolean = true) =
        HealthConnectStatus(
            isAvailable = true,
            granted = granted.toSet(),
            weightSyncRequested = sync,
            isPastDataSupported = pastData
        )

    @Test
    fun anyPermissionMeansConnected() {
        assertFalse(status().isConnected)
        listOf(
            HealthConnectStatus.WRITE_SESSIONS, HealthConnectStatus.WRITE_CALORIES,
            HealthConnectStatus.READ_WEIGHT, HealthConnectStatus.WRITE_WEIGHT
        ).forEach { assertTrue(it, status(it).isConnected) }
        // useless on its own
        assertFalse(status(HealthConnectStatus.READ_PAST_DATA).isConnected)
    }

    @Test
    fun workoutsAreExportedWithEitherPermission() {
        assertTrue(status(HealthConnectStatus.WRITE_SESSIONS).canExportWorkouts)
        assertTrue(status(HealthConnectStatus.WRITE_CALORIES).canExportWorkouts)
        assertFalse(status(HealthConnectStatus.WRITE_CALORIES).canExportSessions)
        assertFalse(status(HealthConnectStatus.READ_WEIGHT, sync = true).canExportWorkouts)
    }

    @Test
    fun weightSyncNeedsThePreferenceAndOnePermission() {
        assertFalse(status(HealthConnectStatus.READ_WEIGHT).isWeightSyncActive)
        assertFalse(status(HealthConnectStatus.WRITE_SESSIONS, sync = true).isWeightSyncActive)
        assertTrue(status(HealthConnectStatus.READ_WEIGHT, sync = true).isWeightSyncActive)
        assertTrue(status(HealthConnectStatus.WRITE_WEIGHT, sync = true).isWeightSyncActive)
    }

    @Test
    fun pastDataIsOnlyAskedWhenWeightsAreRead() {
        assertTrue(status(HealthConnectStatus.READ_WEIGHT, sync = true).needsPastDataPermission)
        assertFalse(status(HealthConnectStatus.READ_WEIGHT).needsPastDataPermission)
        assertFalse(status(HealthConnectStatus.WRITE_WEIGHT, sync = true).needsPastDataPermission)
        assertFalse(status(HealthConnectStatus.READ_WEIGHT, sync = true, pastData = false).needsPastDataPermission)
        assertFalse(
            status(HealthConnectStatus.READ_WEIGHT, HealthConnectStatus.READ_PAST_DATA, sync = true)
                .needsPastDataPermission
        )
        assertEquals(emptySet<String>(), status(pastData = false).pastDataPermissions)
    }
}
