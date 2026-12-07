package agdesigns.elevatefitness.service

import agdesigns.elevatefitness.shared.WORKOUT_NOTIFICATION_BRIDGE_TAG
import android.content.Context
import android.util.Log
import androidx.wear.phone.interactions.notifications.BridgingConfig
import androidx.wear.phone.interactions.notifications.BridgingManager

/**
 * Data shown by the watch's ongoing workout notification (see [WorkoutService]).
 */
data class WorkoutNotificationState(
    val exerciseName: String? = null,
    val setsPerExercise: List<Int> = emptyList(),
    val setsDonePerExercise: List<Int> = emptyList(),
    // wall clock time at which the ongoing rest ends, null when not resting
    val restEndMillis: Long? = null,
)

/**
 * Starting with Wear OS 7 the phone's workout Live Update can be bridged to the watch. While the
 * watch shows its own workout notification, stop bridging that one (and only that one) to avoid
 * duplicates. Bridging stays enabled otherwise, so a phone-only workout still shows on the watch.
 */
fun setPhoneWorkoutNotificationBridging(context: Context, bridged: Boolean) {
    val config = BridgingConfig.Builder(context, true).apply {
        if (!bridged) addExcludedTag(WORKOUT_NOTIFICATION_BRIDGE_TAG)
    }.build()
    try {
        BridgingManager.fromContext(context).setConfig(config)
    } catch (e: Exception) {
        Log.e("NotificationBridging", "Could not set the bridging config", e)
    }
}
