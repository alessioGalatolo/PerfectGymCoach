package agdesigns.elevatefitness.ui.screens.workout.components

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.shared.R as sharedR
import agdesigns.elevatefitness.ui.common.IconAndLabel
import agdesigns.elevatefitness.ui.common.supportsPictureInPicture
import agdesigns.elevatefitness.ui.screens.workout.CurrentExerciseState
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon as AndroidIcon
import android.util.Rational
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

private val ASPECT_RATIO = Rational(4, 3)
private const val ACTION_MAIN = "agdesigns.elevatefitness.WORKOUT_MAIN_ACTION"

/** What the main button of the workout does now. */
data class WorkoutMainAction(@DrawableRes val icon: Int, val label: String, val onClick: () -> Unit)

/**
 * Keeps the workout on top of the other apps in a small window, see [WorkoutPictureInPicture]. Null if
 * the device can't.
 */
@Composable
fun pictureInPictureAction(): IconAndLabel? {
    val activity = LocalActivity.current ?: return null
    if (!supportsPictureInPicture(activity)) return null
    return IconAndLabel(
        icon = sharedR.drawable.ic_picture_in_picture,
        label = stringResource(R.string.picture_in_picture)
    ) {
        activity.enterPictureInPictureMode(
            PictureInPictureParams.Builder().setAspectRatio(ASPECT_RATIO).build()
        )
    }
}

/** The workout in the small window: the next set, the rest left and a button for [mainAction]. */
@Composable
fun WorkoutPictureInPicture(
    currentExerciseState: CurrentExerciseState,
    weightUnit: String,
    mainAction: WorkoutMainAction
) {
    MainActionInWindow(mainAction)
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(8.dp)
    ) {
        Text(
            currentExerciseState.exerciseTitle ?: stringResource(R.string.end_of_workout),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        WorkoutGlance(currentExerciseState, weightUnit)
    }
}

/** What to see from far: the rest left (or the time of the workout) and the next set. */
@Composable
fun WorkoutGlance(currentExerciseState: CurrentExerciseState, weightUnit: String) {
    val exercise = currentExerciseState.currentExercise
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val timer = currentExerciseState.exerciseTimerSecs ?: currentExerciseState.restTimeSecs
        Text(
            timer?.let { stringResource(R.string.pip_seconds, it) }
                ?: currentExerciseState.workoutTimeFormatted,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary
        )
        if (timer != null) {
            val progress = if (currentExerciseState.exerciseTimerSecs != null)
                currentExerciseState.exerciseTimerProgress else currentExerciseState.restProgress
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        if (exercise != null && currentExerciseState.setsDone < exercise.reps.size) {
            Text(
                stringResource(
                    R.string.pip_next_set,
                    currentExerciseState.setsDone + 1,
                    exercise.reps.size,
                    currentExerciseState.repsBottomBar,
                    currentExerciseState.weightBottomBar,
                    weightUnit
                ),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** The content of the small window can't be tapped, the system draws its buttons. */
@Composable
private fun MainActionInWindow(mainAction: WorkoutMainAction) {
    val activity = LocalActivity.current ?: return
    val currentAction by rememberUpdatedState(mainAction)
    DisposableEffect(activity) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = currentAction.onClick()
        }
        ContextCompat.registerReceiver(
            activity, receiver, IntentFilter(ACTION_MAIN), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { activity.unregisterReceiver(receiver) }
    }
    LaunchedEffect(activity, mainAction.icon, mainAction.label) {
        val intent = PendingIntent.getBroadcast(
            activity, 0, Intent(ACTION_MAIN).setPackage(activity.packageName),
            PendingIntent.FLAG_IMMUTABLE
        )
        activity.setPictureInPictureParams(
            PictureInPictureParams.Builder()
                .setAspectRatio(ASPECT_RATIO)
                .setActions(
                    listOf(
                        RemoteAction(
                            AndroidIcon.createWithResource(activity, mainAction.icon),
                            mainAction.label, mainAction.label, intent
                        )
                    )
                )
                .build()
        )
    }
}
