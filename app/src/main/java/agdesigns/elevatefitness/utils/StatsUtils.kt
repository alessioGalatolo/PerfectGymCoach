package agdesigns.elevatefitness.utils

import androidx.annotation.DrawableRes
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.ExerciseRecordAndEquipment
import agdesigns.elevatefitness.ui.screens.statistics.TimeFrame
import agdesigns.elevatefitness.shared.Equipment
import agdesigns.elevatefitness.shared.maybeKgToLb
import kotlin.math.exp
import kotlin.math.pow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.yearMonth
import kotlinx.datetime.monthsUntil
import kotlinx.datetime.plus
import agdesigns.elevatefitness.shared.today
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.plusDays
import agdesigns.elevatefitness.shared.minusDays
import kotlinx.datetime.daysUntil

// Built-in exercises that move two separate loads at once, e.g. one cable per hand: the weight
// entered is that of a single load
private val TWO_LOAD_EXERCISES = setOf(
    "exercise_cable_crossover_name",
    "exercise_cable_rear_delt_fly_name",
)

fun isTwoLoadExercise(nameResKey: String) = nameResKey in TWO_LOAD_EXERCISES

/**
 * How many times the weight entered for a set is lifted at once: the plates go on both sides of
 * a barbell, a dumbbell is entered per hand, and some cable exercises use one cable per hand.
 */
fun loadsPerSet(equipment: Equipment, nameResKey: String): Int = when {
    equipment == Equipment.BARBELL || equipment == Equipment.DUMBBELL -> 2
    isTwoLoadExercise(nameResKey) -> 2
    else -> 1
}

/**
 * Total weight of a set, from the weight entered (per load and without tare). With
 * [includeBodyweight] false body weight exercises only count the added weight, since their tare
 * is the user's weight, which changes on its own.
 */
fun totalLoad(
    weight: Float,
    tare: Float,
    equipment: Equipment,
    nameResKey: String,
    includeBodyweight: Boolean = true
): Float {
    val added = weight * loadsPerSet(equipment, nameResKey)
    return if (equipment == Equipment.BODY_WEIGHT && !includeBodyweight) added else added + tare
}

fun computeVolume(
    weights: List<Float>,
    reps: List<Int>,
    tare: Float,
    equipment: Equipment,
    nameResKey: String
): Float {
    if (weights.size != reps.size)
        throw Exception("Weights and reps must be the same size")
    val loads = loadsPerSet(equipment, nameResKey)
    var volume = 0f
    volume += tare * reps.sum()
    volume += weights.zip(reps) { weight, rep -> weight * rep * loads }.sum()
    return volume
}

fun generateVolumeProgressionData(
    records: List<ExerciseRecordAndEquipment>,
    timeFrame: TimeFrame,
    useImperialSystem: Boolean
): List<Pair<String, Float>> {
    val today = today()

    // Pre-compute volumes per record
    val dateVolumePairs: List<Pair<LocalDate, Float>> = records.map {
        it.date.toLocalDate() to maybeKgToLb(
            computeVolume(it.weights, it.reps, it.tare, it.equipment, it.nameResKey),
            useImperialSystem
        )
    }

    fun sumByDay(): Map<LocalDate, Float> =
        dateVolumePairs
            .groupBy { it.first }
            .mapValues { (_, list) -> list.fold(0f) { acc, pair -> acc + pair.second } }

    fun sumByMonth(): Map<YearMonth, Float> =
        dateVolumePairs
            .groupBy { it.first.yearMonth }
            .mapValues { (_, list) -> list.fold(0f) { acc, pair -> acc + pair.second } }

    return when (timeFrame) {
        TimeFrame.WEEK -> {
            val sums = sumByDay()
            val start = today.minusDays(6)
            (0..6).map { i ->
                val day = start.plusDays(i.toLong())
                day.formatWeekday() to (sums[day] ?: 0f)
            }
        }

        TimeFrame.MONTH -> {
            if (dateVolumePairs.isEmpty()) return emptyList()
            val sums = sumByDay()
            val startDate = dateVolumePairs.minOf { it.first } // only back to oldest entry
            val endDate = today
            val daysBetween = startDate.daysUntil(endDate)
            (0..daysBetween).map { i ->
                val d = startDate.plusDays(i.toLong())
                d.formatDayMonth() to (sums[d] ?: 0f)
            }
        }

        TimeFrame.YEAR -> {
            if (dateVolumePairs.isEmpty()) return emptyList()
            val sums = sumByMonth()
            val startYm = dateVolumePairs.minOf { it.first }.yearMonth // only back to oldest entry
            val endYm = today.yearMonth
            val monthsBetween = startYm.monthsUntil(endYm)
            (0..monthsBetween).map { i ->
                val ym = startYm.plus(i, DateTimeUnit.MONTH)
                ym.formatMonth() to (sums[ym] ?: 0f)
            }
        }

        TimeFrame.ALL_TIME -> {
            if (dateVolumePairs.isEmpty()) return emptyList()
            val sums = sumByMonth()
            val startYm = sums.keys.minOrNull()!!
            val endYm = today.yearMonth
            val monthsBetween = startYm.monthsUntil(endYm)
            (0..monthsBetween).map { i ->
                val ym = startYm.plus(i, DateTimeUnit.MONTH)
                ym.formatMonthYear() to (sums[ym] ?: 0f)
            }
        }
    }
}

enum class OneRepMaxFormula(val displayName: String) {
    EPLEY("Epley"),
    BRZYCKI("Brzycki"),
    LOMBARDI("Lombardi"),
    OCONNER("O'Conner"),
    WATHEN("Wathen"),
    LANDER("Lander")
}

/** Estimated 1RM as total load: both sides (barbell/dumbbell) plus tare. */
fun estimate1RM(record: ExerciseRecordAndEquipment, formula: OneRepMaxFormula = OneRepMaxFormula.EPLEY): Float {
    return record.reps.zip(record.weights).maxOfOrNull { (reps, weight) ->
        val totalWeight = totalLoad(weight, record.tare, record.equipment, record.nameResKey)
        oneRepMax(totalWeight, reps, formula)
    } ?: 0f
}

fun oneRepMax(weight: Float, reps: Int, formula: OneRepMaxFormula): Float {
    return when (formula) {
        OneRepMaxFormula.EPLEY -> weight * (1 + reps / 30f)
        OneRepMaxFormula.BRZYCKI -> if (reps in 1..10) weight * (36f / (37f - reps)) else weight
        OneRepMaxFormula.LOMBARDI -> weight * reps.toDouble().pow(0.10).toFloat()
        OneRepMaxFormula.OCONNER -> weight * (1 + 0.025f * reps)
        OneRepMaxFormula.WATHEN -> weight * (100f / (48.8f + 53.8f * exp(-0.075f * reps)))
        OneRepMaxFormula.LANDER -> weight * (100f / (101.3f - 2.67123f * reps))
    }
}

data class VolumeComparison(
    val count: Float,
    val nameResId: Int,
    @DrawableRes val icon: Int
)

private data class ComparisonObject(val weightKg: Float, val nameResId: Int, @DrawableRes val icon: Int)

private val volumeComparisonObjects = listOf(
    ComparisonObject(4f, R.string.volume_comparison_cat, sharedR.drawable.ic_pets),
    ComparisonObject(10f, R.string.volume_comparison_bicycle, sharedR.drawable.ic_directions_bike),
    ComparisonObject(70f, R.string.volume_comparison_person, sharedR.drawable.ic_person),
    ComparisonObject(200f, R.string.volume_comparison_motorcycle, sharedR.drawable.ic_two_wheeler),
    ComparisonObject(300f, R.string.volume_comparison_bear, sharedR.drawable.ic_pets),
    ComparisonObject(1_500f, R.string.volume_comparison_car, sharedR.drawable.ic_directions_car),
    ComparisonObject(6_000f, R.string.volume_comparison_elephant, sharedR.drawable.ic_pets),
    ComparisonObject(7_500f, R.string.volume_comparison_truck, sharedR.drawable.ic_local_shipping),
    ComparisonObject(12_000f, R.string.volume_comparison_bus, sharedR.drawable.ic_directions_bus),
    ComparisonObject(50_000f, R.string.volume_comparison_train, sharedR.drawable.ic_train),
    ComparisonObject(80_000f, R.string.volume_comparison_airplane, sharedR.drawable.ic_flight),
    ComparisonObject(2_000_000f, R.string.volume_comparison_shuttle, sharedR.drawable.ic_rocket_launch),
)

fun getVolumeComparison(totalVolume: Double, useImperialSystem: Boolean): VolumeComparison? {
    if (totalVolume <= 0) return null
    val volumeKg = if (useImperialSystem) totalVolume / 2.20462 else totalVolume
    val best = volumeComparisonObjects.sortedByDescending { it.weightKg }
        .firstOrNull { it.weightKg <= volumeKg }
        ?: volumeComparisonObjects.minByOrNull { it.weightKg }!!
    return VolumeComparison(
        count = (volumeKg / best.weightKg).toFloat(),
        nameResId = best.nameResId,
        icon = best.icon
    )
}