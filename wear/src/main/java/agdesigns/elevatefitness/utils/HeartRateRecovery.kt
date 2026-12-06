package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.shared.SmartRestParams
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Heart rate based estimation of the recovery between sets (smart rest).
 *
 * The heart rate is considered recovered once it dropped by [SmartRestParams.recoveryFraction] of
 * how much the set raised it above the baseline (a low percentile of the workout heart rates).
 * Heart rate maps are keyed by seconds on the workout heart rate timeline, see
 * WorkoutState.heartRateBySecond.
 */
class HeartRateRecovery(val params: SmartRestParams = SmartRestParams()) {

    fun baseline(heartRates: Collection<Int>): Int? {
        if (heartRates.isEmpty()) return null
        val sorted = heartRates.sorted()
        return sorted[((sorted.size - 1) * params.baselinePercentile.coerceIn(0f, 1f)).toInt()]
    }

    fun smoothed(heartRateBySecond: Map<Long, Int>, latestSecs: Long): Int? =
        ((latestSecs - max(params.smoothingWindowSecs, 1L) + 1)..latestSecs)
            .mapNotNull { heartRateBySecond[it] }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.roundToInt()

    // when the set barely raised the heart rate the target is >= peak, i.e., already recovered
    fun target(baseline: Int, peak: Int): Int = max(
        baseline + ((peak - baseline) * (1f - params.recoveryFraction)).roundToInt(),
        baseline + params.minTargetAboveBaseline
    )

    /**
     * Whether the heart rate at second [secs] counts as recovered. Besides being at or below the
     * target, the heart rate has to be past the post-set peak: it keeps rising for a while after
     * the set (physiological and sensor lag), so nothing is decided during the first
     * [SmartRestParams.settleSecs] of rest, and afterwards the smoothed heart rate has to be
     * [SmartRestParams.minDropFromPeak] below the peak, or the peak has to be at least
     * [SmartRestParams.settleSecs] old (flat heart rate after a set that barely raised it).
     */
    fun isRecovered(
        secs: Long,
        restStartSecs: Long,
        smoothed: Int,
        target: Int,
        peak: Int,
        peakSecs: Long,
    ): Boolean {
        if (secs < restStartSecs + params.settleSecs) return false
        if (smoothed > target) return false
        return smoothed <= peak - params.minDropFromPeak || secs - peakSecs >= params.settleSecs
    }

    companion object {
        // 0 at the peak, 1 once the target is reached
        fun progress(peak: Int, target: Int, current: Int): Float {
            if (peak <= target) return 1f
            return ((peak - current).toFloat() / (peak - target).toFloat()).coerceIn(0f, 1f)
        }
    }
}
