package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.BodyWeight
import kotlinx.datetime.LocalDate
import agdesigns.elevatefitness.shared.toLocalDate
import agdesigns.elevatefitness.shared.minusDays

private const val TREND_DAYS = 30L

data class DailyWeight(val date: LocalDate, val weight: Float)

/** [points] go from the weight compared against to the latest one, at least two. */
data class BodyWeightTrend(val points: List<DailyWeight>) {
    val since: LocalDate get() = points.first().date
    val change: Float get() = points.last().weight - points.first().weight
}

/** The last weight of each day, oldest first: earlier ones are often typos corrected right after. */
fun dailyWeights(history: List<BodyWeight>): List<DailyWeight> =
    history.sortedBy { it.date }
        .associate { it.date.toLocalDate() to it.weight }
        .map { (date, weight) -> DailyWeight(date, weight) }

/**
 * Compares the latest weight with the one the user had a month before it, or with the oldest one
 * if there is none that old. Null if there is only the weight of one day.
 */
fun bodyWeightTrend(history: List<BodyWeight>): BodyWeightTrend? {
    val weights = dailyWeights(history)
    if (weights.size < 2) return null
    val monthBefore = weights.last().date.minusDays(TREND_DAYS)
    val start = weights.indexOfLast { it.date <= monthBefore }.coerceAtLeast(0)
    return BodyWeightTrend(weights.drop(start))
}
