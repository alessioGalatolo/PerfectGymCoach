package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.shared.Equipment
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeTest {
    @Test
    fun barbellAndDumbbellWeightsArePerSide() {
        // 2 x 20 kg plates on a 20 kg bar, 5 reps
        assertEquals(300f, computeVolume(listOf(20f), listOf(5), 20f, Equipment.BARBELL, "exercise_squat_name"))
        assertEquals(200f, computeVolume(listOf(10f), listOf(10), 0f, Equipment.DUMBBELL, "exercise_dumbbell_curl_name"))
    }

    @Test
    fun twoCableExercisesCountBothCables() {
        assertEquals(
            700f,
            computeVolume(listOf(15f, 20f), listOf(10, 10), 0f, Equipment.CABLES, "exercise_cable_crossover_name")
        )
        assertEquals(
            200f,
            computeVolume(listOf(10f), listOf(10), 0f, Equipment.CABLES, "exercise_cable_rear_delt_fly_name")
        )
    }

    @Test
    fun singleLoadExercisesCountTheWeightOnce() {
        assertEquals(500f, computeVolume(listOf(50f), listOf(10), 0f, Equipment.CABLES, "exercise_cable_row_name"))
        assertEquals(500f, computeVolume(listOf(50f), listOf(10), 0f, Equipment.MACHINE, "exercise_leg_press_name"))
        // custom exercises have no resource key
        assertEquals(500f, computeVolume(listOf(50f), listOf(10), 0f, Equipment.CABLES, ""))
    }

    @Test
    fun bodyweightTareCountsOncePerRep() {
        // 70 kg user with 10 kg added, 8 reps
        assertEquals(640f, computeVolume(listOf(10f), listOf(8), 70f, Equipment.BODY_WEIGHT, "exercise_pullup_name"))
    }

    @Test
    fun totalLoadOfASet() {
        assertEquals(60f, totalLoad(20f, 20f, Equipment.BARBELL, "exercise_squat_name"))
        assertEquals(40f, totalLoad(20f, 0f, Equipment.CABLES, "exercise_cable_crossover_name"))
        assertEquals(20f, totalLoad(20f, 0f, Equipment.CABLES, "exercise_cable_row_name"))
        // records and Health Connect leave the user's weight out of bodyweight exercises
        assertEquals(10f, totalLoad(10f, 70f, Equipment.BODY_WEIGHT, "exercise_pullup_name", includeBodyweight = false))
        assertEquals(80f, totalLoad(10f, 70f, Equipment.BODY_WEIGHT, "exercise_pullup_name"))
    }

    @Test(expected = Exception::class)
    fun mismatchedSetsAreRejected() {
        computeVolume(listOf(10f, 20f), listOf(10), 0f, Equipment.MACHINE, "")
    }
}
