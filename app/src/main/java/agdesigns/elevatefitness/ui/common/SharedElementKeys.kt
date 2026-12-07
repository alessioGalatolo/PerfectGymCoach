package agdesigns.elevatefitness.ui.common

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.SharedContentState


data class SharedElementKey(
    val destination: String,
    val type: SharedElementType,
    val idInt: Int = 0,
    val idLong: Long = 0L,
    val idString: String = ""
)

enum class SharedElementType {
    Bounds,
    Image,
    Title,
    Description,
}

object SharedElementGeneralKeys {
    const val FAB_TO_VIEW = "fab2view"
}

/**
 * Keys for the exercise -> [agdesigns.elevatefitness.ui.screens.add_exercise.AddExerciseDialog]
 * container transform. A catalogue exercise is keyed by its exerciseId, an exercise already in a
 * program by its programExerciseId: the two id spaces overlap, so they need separate namespaces,
 * otherwise a program exercise could match an unrelated catalogue exercise shown next to it.
 */
fun addExerciseDialogKey(
    type: SharedElementType,
    exerciseId: Long,
    programExerciseId: Long? = null,
) = if (programExerciseId != null)
    SharedElementKey("AddExerciseDialog", type, idLong = programExerciseId, idString = "programExercise")
else
    SharedElementKey("AddExerciseDialog", type, idLong = exerciseId)

/**
 * Keys for the program -> Workout container transform. programId is null for an empty workout and
 * 0L when resuming (or when the program is inferred), so those get their own namespaces.
 */
fun workoutKey(
    type: SharedElementType,
    programId: Long?,
    resumeWorkout: Boolean = false,
) = SharedElementKey(
    "Workout",
    type,
    idLong = programId ?: 0L,
    idString = when {
        resumeWorkout -> "resume"
        programId == null -> "empty"
        else -> ""
    }
)

private object EnabledSharedContent : SharedTransitionScope.SharedContentConfig

private object DisabledSharedContent : SharedTransitionScope.SharedContentConfig {
    override val SharedContentState.isEnabled: Boolean
        get() = false
}

/**
 * Turns a shared element on or off. Used to switch off a container transform whose source stays
 * on screen next to its destination in multi-pane layouts: both would be visible in the target
 * state with the same key, and the transform would come from a pane that is not going anywhere.
 */
fun sharedContentEnabled(enabled: Boolean): SharedTransitionScope.SharedContentConfig =
    if (enabled) EnabledSharedContent else DisabledSharedContent
