package agdesigns.elevatefitness.widget

import agdesigns.elevatefitness.shared.PairedPhone
import agdesigns.elevatefitness.shared.WidgetDataSerializer
import agdesigns.elevatefitness.shared.grpc.Workout
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.data.WearDataLayerRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import agdesigns.elevatefitness.shared.today
import agdesigns.elevatefitness.shared.plusWeeks

@OptIn(ExperimentalHorologistApi::class)
val WIDGET_DATA_PATH = WearDataLayerRegistry.dataStorePath(Workout.WidgetData::class)

private const val TAG = "WidgetData"
private const val UPDATE_TIMEOUT_MILLIS = 9_000L

/**
 * What the phone last sent, null if it never did. The data item is stored on the watch, so this
 * also works while the phone is unreachable.
 */
@OptIn(ExperimentalHorologistApi::class)
suspend fun readWidgetData(context: Context): Workout.WidgetData? = try {
    // without a host it matches the items of every node
    val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(WIDGET_DATA_PATH).build()
    val itemsByNode = Wearable.getDataClient(context).getDataItems(uri).await().let { buffer ->
        try {
            buffer.associate { it.uri.host to it.data }
        } finally {
            buffer.release()
        }
    }
    val data = if (itemsByNode.size <= 1) itemsByNode.values.firstOrNull()
    else coroutineScope {
        // a phone used in the past also left its data
        val phone = PairedPhone.evaluate(
            WearDataLayerRegistry.fromContext(context.applicationContext, this)
        )
        itemsByNode[phone] ?: itemsByNode.values.first()
    }
    data?.let { WidgetDataSerializer.readFrom(it.inputStream()) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.e(TAG, "Error reading the widget data", e)
    null
}

/** Draws the widget again, e.g., when the phone sends new data. */
suspend fun updateWorkoutWidget(context: Context) {
    try {
        withTimeoutOrNull(UPDATE_TIMEOUT_MILLIS) { WorkoutWidget().triggerUpdateAll(context) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Error updating the widget", e)
    }
}

/** The day after the week the data refers to. */
val Workout.WidgetData.weekEnd: LocalDate
    get() = LocalDate.fromEpochDays(weekStartEpochDay).plusWeeks(1)

/** Workouts done this week, also if the phone has not sent anything since the last one. */
fun Workout.WidgetData.workoutsDone(today: LocalDate): Int =
    if (today < weekEnd) workoutsThisWeek else 0

/** The count of workouts starts over with the week, without anything being sent by the phone. */
fun scheduleWeekEndUpdate(context: Context, weekEnd: LocalDate) {
    if (weekEnd <= today()) return
    // inexact and without waking up the watch, nobody is looking at the widget then
    context.getSystemService(AlarmManager::class.java).set(
        AlarmManager.RTC,
        weekEnd.atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds(),
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WeekEndReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    )
}

class WeekEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                updateWorkoutWidget(context.applicationContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
