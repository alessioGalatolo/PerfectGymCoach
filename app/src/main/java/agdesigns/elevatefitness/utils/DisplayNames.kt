package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.GENERATED_PLAN_PREFIX
import agdesigns.elevatefitness.data.db.entity.GENERATED_PROGRAM_PREFIX
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale
import kotlin.time.Instant
import agdesigns.elevatefitness.shared.toLocalDate

// Names shown for plans and programs: the generated ones and the copies are stored encoded

private fun getGoalResource(key: String): Int = when (key) {
    "goals_hypertrophy" -> R.string.goals_hypertrophy
    "goals_strength" -> R.string.goals_strength
    "goals_endurance" -> R.string.goals_endurance
    "goals_cardio" -> R.string.goals_cardio
    else -> R.string.goals_error
}

@Composable
fun getPlanDisplayName(name: String): String {
    // check if generated program, otherwise return original name
    return if (name.startsWith(GENERATED_PLAN_PREFIX)) {
        val noPrefix = name.removePrefix(GENERATED_PLAN_PREFIX)
        val parts = noPrefix.split("/****/")
        val millis = parts[2].toLong()
        val date = Instant.fromEpochMilliseconds(millis).toLocalDate()
        val goal = stringResource(getGoalResource(parts[1]))
        val goalFormatted = goal.lowercase().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }
        val baseName = goalFormatted + " - " + date.formatDayMonthAndYear()
        if (parts.size > 3) {
            stringResource(
                R.string.copy_of_plan_name,
                parts[3].replace("copy", "").length,
                baseName
            )
        } else {
            baseName
        }
    } else if (name.contains("/****/copy")) {
        val parts = name.split("/****/")
        val baseName = parts[0]
        val copies = parts[1].replace("copy", "").length
        stringResource(
            R.string.copy_of_plan_name,
            copies,
            baseName
        )
    } else {
        name
    }
}

fun getPlanDisplayName(name: String, context: Context): String {
    return if (name.startsWith(GENERATED_PLAN_PREFIX)) {
        val noPrefix = name.removePrefix(GENERATED_PLAN_PREFIX)
        val parts = noPrefix.split("/****/")
        val millis = parts[2].toLong()
        val date = Instant.fromEpochMilliseconds(millis).toLocalDate()
        val goal = context.getString(getGoalResource(parts[1]))
        val goalFormatted = goal.lowercase().replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
        }
        val baseName = goalFormatted + " - " + date.formatDayMonthAndYear()
        if (parts.size > 3) {
            context.getString(
                R.string.copy_of_plan_name,
                parts[3].replace("copy", "").length,
                baseName
            )
        } else {
            baseName
        }
    } else if (name.contains("/****/copy")) {
        val parts = name.split("/****/")
        val baseName = parts[0]
        val copies = parts[1].replace("copy", "").length
        context.getString(R.string.copy_of_plan_name, copies, baseName)
    } else {
        name
    }
}

@Suppress("SimplifiableCallChain") // if we simplify, stringResource won't work
@Composable
fun getProgramDisplayName(name: String): String {
    // check if generated program, otherwise return original name
    return if (name.startsWith(GENERATED_PROGRAM_PREFIX)) {
        name.removePrefix(GENERATED_PROGRAM_PREFIX).split(", ").map {
            stringResource(getMuscleResource(it))
        }.joinToString(", ")
    } else if (name == "[Unbound Workout]") {
        stringResource(R.string.unbound_workout_name)
    } else {
        name
    }
}

fun getProgramDisplayName(name: String, context: Context): String {
    // check if generated program, otherwise return original name
    return if (name.startsWith(GENERATED_PROGRAM_PREFIX)) {
        name.removePrefix(GENERATED_PROGRAM_PREFIX).split(", ").joinToString(", ") {
            context.getString(getMuscleResource(it))
        }
    } else if (name == "[Unbound Workout]") {
        context.getString(R.string.unbound_workout_name)
    } else {
        name
    }
}
