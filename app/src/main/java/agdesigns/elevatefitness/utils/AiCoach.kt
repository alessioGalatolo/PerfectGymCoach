package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.data.db.entity.WorkoutPlanDifficulty
import agdesigns.elevatefitness.data.db.entity.WorkoutPlanGoal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * What the AI coach says is decided here, not by the model: Gemini Nano is good at writing but
 * draws wrong conclusions from raw numbers (e.g. it told users coming back weaker after a break to
 * add weight). The prompts only contain conclusions, and the advice to give, for it to put into words.
 *
 * The answer can be in any language (the Play Store translates the app), so nothing here may
 * depend on the language of the model output.
 */

/** [weight] is the one shown to the user, [load] the total in kg (see [totalLoad]). */
data class CoachSet(val amount: Int, val weight: Float, val load: Float)

/** An exercise of a workout. Sets do not include warm-ups, [previous] sessions are oldest first. */
data class CoachExercise(
    val name: String,
    val durationBased: Boolean,
    // e.g. "per dumbbell", blank if there is nothing to explain
    val weightNote: String,
    val today: List<CoachSet>,
    val previous: List<List<CoachSet>>
)

enum class CoachOutcome { NEW, BETTER, SAME, WORSE }

/** A finished workout, all that the recap can talk about. */
data class CoachWorkout(
    // null if the workout is not part of a plan
    val name: String?,
    val minutes: Long,
    val volume: Double,
    // 0-100, null if the user did not rate it
    val effort: Int?,
    val exercises: List<CoachExercise>,
    // already in words, most notable first
    val records: List<String>,
    // of the last time this same workout was done, null if it never was
    val lastVolume: Double?,
    val lastDaysAgo: Long?,
    // since the previous workout of any kind, null if this is the first one
    val daysSincePreviousWorkout: Long?,
    val workoutsLastFourWeeks: Int,
    // null if the user had not started training yet
    val workoutsFourWeeksBefore: Int?
)

data class CoachPlanExercise(
    val name: String,
    val reps: List<Int>,
    val rest: List<Int>,
    val durationBased: Boolean,
    val supersetWith: String?,
    // how to do it, blank if unknown
    val description: String = ""
)

data class CoachPlanWorkout(
    val name: String,
    // resource keys, empty if unknown
    val muscles: Set<String>,
    val exercises: List<CoachPlanExercise>
)

private enum class BestSet { ONE_REP_MAX, AMOUNT }

private const val BREAK_DAYS = 10
private const val HARD_EFFORT = 80
private const val STALLED_SESSIONS = 3
// once a week, in 4 weeks
private const val REGULAR_WORKOUTS = 4
private const val MAX_EXERCISES = 6
private const val MAX_RECORDS = 3

private fun best(sets: List<CoachSet>): Pair<BestSet, Double>? = when {
    sets.isEmpty() -> null
    sets.all { it.load <= 0f } -> BestSet.AMOUNT to sets.maxOf { it.amount }.toDouble()
    else -> BestSet.ONE_REP_MAX to
        sets.maxOf { oneRepMax(it.load, it.amount, OneRepMaxFormula.EPLEY).toDouble() }
}

private fun work(sets: List<CoachSet>, kind: BestSet) =
    sets.sumOf { if (kind == BestSet.ONE_REP_MAX) it.amount * it.load.toDouble() else it.amount.toDouble() }

private fun change(from: Double, to: Double) = if (from <= 0.0) 0.0 else (to - from) / from

/** How [today] went compared with [before]: first the best set counts, then the work done. */
fun compareSessions(before: List<CoachSet>, today: List<CoachSet>): CoachOutcome {
    val (oldKind, old) = best(before) ?: return CoachOutcome.NEW
    val (newKind, new) = best(today) ?: return CoachOutcome.NEW
    if (oldKind != newKind) {
        // weight added to (or removed from) a body weight exercise
        return if (newKind == BestSet.ONE_REP_MAX) CoachOutcome.BETTER else CoachOutcome.WORSE
    }
    val best = change(old, new)
    val work = change(work(before, oldKind), work(today, newKind))
    return when {
        best > 0.01 -> CoachOutcome.BETTER
        best < -0.01 -> CoachOutcome.WORSE
        work > 0.02 -> CoachOutcome.BETTER
        work < -0.02 -> CoachOutcome.WORSE
        else -> CoachOutcome.SAME
    }
}

val CoachExercise.outcome: CoachOutcome
    get() = previous.lastOrNull()?.let { compareSessions(it, today) } ?: CoachOutcome.NEW

/** Sessions in a row with the same result, today included. */
val CoachExercise.stalledSessions: Int
    get() = 1 + previous.asReversed().takeWhile { compareSessions(it, today) == CoachOutcome.SAME }.size

private fun CoachExercise.changeSize(): Double {
    val (oldKind, old) = previous.lastOrNull()?.let(::best) ?: return 0.0
    val (newKind, new) = best(today) ?: return 0.0
    return if (oldKind == newKind) abs(change(old, new)) else 1.0
}

val CoachWorkout.outcome: CoachOutcome
    get() {
        val outcomes = exercises.map { it.outcome }
        val better = outcomes.count { it == CoachOutcome.BETTER }
        val worse = outcomes.count { it == CoachOutcome.WORSE }
        return when {
            outcomes.all { it == CoachOutcome.NEW } -> CoachOutcome.NEW
            better > worse -> CoachOutcome.BETTER
            worse > better -> CoachOutcome.WORSE
            else -> CoachOutcome.SAME
        }
    }

private val CoachWorkout.afterBreak: Boolean
    get() = (daysSincePreviousWorkout ?: 0) >= BREAK_DAYS

/** The one thing to do next time, picked by simple and safe rules. */
fun nextTimeAdvice(workout: CoachWorkout): String {
    val hard = (workout.effort ?: 0) >= HARD_EFFORT
    val worst = workout.exercises.filter { it.outcome == CoachOutcome.WORSE }.maxByOrNull { it.changeSize() }
    val stalled = workout.exercises.filter { it.stalledSessions >= STALLED_SESSIONS }
        .maxByOrNull { it.stalledSessions }
    return when {
        workout.outcome == CoachOutcome.NEW ->
            "repeat the same exercises with the same weights and focus on technique, add weight only once every set feels under control."
        workout.afterBreak && workout.outcome != CoachOutcome.BETTER ->
            "repeat today's weights, do not go straight back to the ones used before the break, and build up again little by little over the next workouts."
        worst != null && hard ->
            "do not add weight to ${worst.name}: get some more rest before the workout and between the sets, and first get back to the previous result."
        worst != null ->
            "do not add weight to ${worst.name} yet, first get back to the result of last time."
        stalled != null && stalled.today.all { it.load <= 0f } ->
            if (stalled.durationBased) "hold each set of ${stalled.name} for a few seconds more."
            else "try to do one more rep in each set of ${stalled.name}."
        stalled != null && hard ->
            "keep the weight of ${stalled.name} but rest a bit longer between the sets, and try to do one more rep in the first one."
        stalled != null ->
            "add the smallest possible amount of weight to ${stalled.name}, even if it means doing a rep or two less."
        hard ->
            "keep these same weights and make them feel easier before adding more."
        else ->
            "keep going like this, and add a little weight only to the exercises where every set was done with good technique."
    }
}

private fun effortInWords(effort: Int) = when {
    effort < 35 -> "easy"
    effort < 65 -> "moderate"
    effort < HARD_EFFORT -> "hard"
    else -> "very hard"
}

private fun daysAgo(days: Long) = when (days) {
    0L -> "earlier the same day"
    1L -> "1 day ago"
    else -> "$days days ago"
}

/** e.g. "3 sets of 8 reps with 80 kg", "8, 8, 7 reps with 75 kg", "5 sets, the best one 10 reps with 50 kg" */
private fun CoachExercise.inWords(sets: List<CoachSet>, weight: (Number) -> String): String {
    val unit = if (durationBased) "seconds" else "reps"
    fun with(set: CoachSet) = if (set.weight <= 0f) "" else
        " with ${weight(set.weight)}" + if (weightNote.isBlank()) "" else " $weightNote"
    val count = if (sets.size == 1) "1 set" else "${sets.size} sets"
    return when {
        sets.distinct().size == 1 -> "$count of ${sets[0].amount} $unit${with(sets[0])}"
        sets.distinctBy { it.weight }.size == 1 -> "${sets.joinToString(", ") { "${it.amount}" }} $unit${with(sets[0])}"
        else -> {
            val top = sets.maxBy { if (it.load <= 0f) it.amount / 1000f else oneRepMax(it.load, it.amount, OneRepMaxFormula.EPLEY).toFloat() }
            "$count, the best one ${top.amount} $unit${with(top)}"
        }
    }
}

/** How the sets changed, spelling out the direction: the model gets it wrong when it only has the two results. */
private fun CoachExercise.changeInWords(before: List<CoachSet>, weight: (Number) -> String): String {
    val unit = if (durationBased) "seconds" else "reps"
    val note = if (weightNote.isBlank()) "" else " $weightNote"
    val oldWeight = before.maxOf { it.weight }
    val newWeight = today.maxOf { it.weight }
    val oldAmount = before.sumOf { it.amount }
    val newAmount = today.sumOf { it.amount }
    val amounts = when {
        newAmount > oldAmount -> "more $unit (from $oldAmount to $newAmount in total)"
        newAmount < oldAmount -> "fewer $unit (from $oldAmount to $newAmount in total)"
        else -> "the same number of $unit"
    }
    return when {
        newWeight > oldWeight && oldWeight <= 0f -> "added weight for the first time, ${weight(newWeight)}, with $amounts"
        newWeight > oldWeight -> "weight up from ${weight(oldWeight)} to ${weight(newWeight)}$note, with $amounts"
        newWeight < oldWeight -> "weight down from ${weight(oldWeight)} to ${weight(newWeight)}$note, with $amounts"
        newWeight <= 0f -> amounts
        else -> "same weight, ${weight(newWeight)}$note, with $amounts"
    }
}

/** English prompt for the recap of [workout], to be written in [language]. */
fun workoutRecapPrompt(
    workout: CoachWorkout,
    language: String,
    personality: Int,
    weight: (Number) -> String,
    volume: (Number) -> String
): String = buildString {
    val outcomes = workout.exercises.groupBy { it.outcome }
    fun count(outcome: CoachOutcome) = outcomes[outcome].orEmpty().size
    val firstEver = workout.daysSincePreviousWorkout == null
    val hasRhythm = !firstEver && !workout.afterBreak

    appendLine("## Facts")
    appendLine(if (workout.name != null) "Workout: ${workout.name}" else "Free workout, not part of a plan")
    appendLine("Duration: ${workout.minutes} min")
    if (workout.volume > 0) {
        val percent = workout.lastVolume?.takeIf { it > 0 }
            ?.let { (change(it, workout.volume) * 100).roundToInt() }
        val compared = when {
            percent == null -> ""
            abs(percent) < 2 -> ", the same as last time"
            percent > 0 -> ", $percent% more than last time"
            else -> ", ${-percent}% less than last time"
        }
        appendLine("Total weight lifted: ${volume(workout.volume)}$compared")
    }
    workout.effort?.let { appendLine("The user rated it as ${effortInWords(it)}: effort $it out of 100") }
    appendLine(
        "Result: " + when (workout.outcome) {
            CoachOutcome.NEW ->
                if (firstEver) "this is the very first workout of the user, a starting point with nothing to compare it with."
                else "first time doing these exercises, a starting point with nothing to compare it with."
            CoachOutcome.BETTER -> "better than last time."
            CoachOutcome.WORSE ->
                if (workout.afterBreak) "weaker than last time, which is normal after a break of ${workout.daysSincePreviousWorkout} days."
                else "worse than last time."
            CoachOutcome.SAME ->
                if (count(CoachOutcome.BETTER) == 0) "the same as last time, no progress." else "mixed, some exercises better and some worse than last time."
        }
    )
    if (workout.lastDaysAgo != null && !workout.afterBreak) appendLine("Last time this workout was done: ${daysAgo(workout.lastDaysAgo)}")

    appendLine()
    appendLine("## Exercises")
    val shown = workout.exercises.sortedByDescending { it.changeSize() }.take(MAX_EXERCISES).toSet()
    workout.exercises.filter { it in shown }.forEach { exercise ->
        val today = exercise.inWords(exercise.today, weight)
        val change = exercise.previous.lastOrNull()?.let { exercise.changeInWords(it, weight) }
        appendLine(
            "- ${exercise.name}: " + when (exercise.outcome) {
                CoachOutcome.NEW -> "$today (first time)"
                CoachOutcome.SAME -> "no change, $today" +
                    if (exercise.stalledSessions >= STALLED_SESSIONS) " (the same for ${exercise.stalledSessions} workouts in a row)" else ""
                CoachOutcome.BETTER -> "better than last time, $change"
                CoachOutcome.WORSE -> "worse than last time, $change"
            }
        )
    }
    if (workout.exercises.size > shown.size) {
        appendLine(
            "Of all ${workout.exercises.size} exercises: ${count(CoachOutcome.BETTER)} better, " +
                "${count(CoachOutcome.SAME)} the same, ${count(CoachOutcome.WORSE)} worse, ${count(CoachOutcome.NEW)} new"
        )
    }

    if (workout.records.isNotEmpty()) {
        appendLine()
        appendLine("## Personal records of today")
        workout.records.take(MAX_RECORDS).forEach { appendLine("- $it") }
        val more = workout.records.size - MAX_RECORDS
        if (more > 0) appendLine("- and $more more")
    }

    if (hasRhythm) {
        appendLine()
        appendLine("## Training rhythm")
        val before = workout.workoutsFourWeeksBefore
        // the model turns the workouts of the 4 weeks into the ones of each week, unless it has both
        val weekly = (workout.workoutsLastFourWeeks / 4f).roundToInt()
        append("${workout.workoutsLastFourWeeks} workouts in the last 4 weeks")
        if (weekly > 0) append(", about $weekly each week")
        appendLine(
            when {
                // no judgement for beginners: the model makes up its own, often a wrong one
                before == null ->
                    if (workout.workoutsLastFourWeeks >= REGULAR_WORKOUTS) ", a regular rhythm" else ""
                before < workout.workoutsLastFourWeeks -> ", more than in the 4 weeks before ($before)"
                before > workout.workoutsLastFourWeeks -> ", fewer than in the 4 weeks before ($before)"
                else -> ", as many as in the 4 weeks before"
            }
        )
    } else if (workout.afterBreak && workout.outcome != CoachOutcome.WORSE) {
        appendLine()
        appendLine("## Training rhythm")
        appendLine("First workout after a break of ${workout.daysSincePreviousWorkout} days.")
    }

    appendLine()
    appendLine("## Your advice to the user")
    appendLine("Next time, ${nextTimeAdvice(workout)}")

    appendLine()
    appendLine("## Task")
    append(
        "The user just finished this workout. Write them a recap, all in $language: 3 or 4 short sentences, " +
            "one paragraph of plain text with no lists, titles or markdown. " +
            "Say how it went, then the one or two most notable exercises or records, then " +
            (if (hasRhythm) "how often they are training, then " else "") +
            "the advice for next time. ${setbackInstruction(personality)} " +
            "Keep the facts and the advice exactly as given: do not change their meaning, do not add other advice and only use numbers written above. " +
            "Write the names of the exercises as they are."
    )
}

/** How the recap should talk about what went worse, by personality level. */
private fun setbackInstruction(personality: Int): String = when (personality) {
    0 -> "Be enthusiastic about what went well and reassuring about what did not. Do not hide it, and do not call it progress."
    1 -> "Be supportive, and kind about what did not go well."
    3 -> "Be direct: say clearly what did not go well or did not improve."
    4 -> "Be blunt and demanding: what did not go well or did not improve comes first, and only real progress is praised. Stick to the facts, about the results and not about the person."
    else -> "Be honest, both about what went well and what did not."
}

/** [text] of the prompt, and how many [guidelines] it asks for. */
data class PlanPrompt(val text: String, val guidelines: Int)

/** English prompt for the summary and guidelines of a plan, to be written in [language]. */
fun planSummaryPrompt(
    workouts: List<CoachPlanWorkout>,
    goal: WorkoutPlanGoal?,
    level: WorkoutPlanDifficulty?,
    language: String
): PlanPrompt {
    val guidelines = planGuidelines(workouts, goal, level)
    return PlanPrompt(planPromptText(workouts, goal, level, guidelines, language), guidelines.size)
}

private fun planPromptText(
    workouts: List<CoachPlanWorkout>,
    goal: WorkoutPlanGoal?,
    level: WorkoutPlanDifficulty?,
    guidelines: List<String>,
    language: String
): String = buildString {
    appendLine("## Plan")
    goal?.let {
        appendLine(
            "Goal: " + when (it) {
                WorkoutPlanGoal.HYPERTROPHY -> "muscle growth"
                WorkoutPlanGoal.STRENGTH -> "strength"
                WorkoutPlanGoal.ENDURANCE -> "muscular endurance"
                WorkoutPlanGoal.CARDIO -> "cardio"
            }
        )
    }
    when (level) {
        WorkoutPlanDifficulty.BEGINNER -> appendLine("Level: beginner")
        WorkoutPlanDifficulty.INTERMEDIATE -> appendLine("Level: intermediate")
        WorkoutPlanDifficulty.ADVANCED -> appendLine("Level: advanced")
        WorkoutPlanDifficulty.AUTO, null -> {}
    }
    appendLine("Number of different workouts: ${workouts.size}, done in order and then repeated from the first one")
    workouts.forEachIndexed { index, workout ->
        appendLine()
        appendLine("Workout ${index + 1}, ${workout.name}:")
        workout.exercises.forEach {
            appendLine("- ${it.name}: ${it.reps.size} x ${range(it.reps)} ${if (it.durationBased) "seconds" else "reps"}")
        }
    }
    appendLine()
    appendLine("## Guidelines to write")
    guidelines.forEachIndexed { index, guideline -> appendLine("${index + 1}. $guideline") }
    appendLine()
    appendLine("## Task")
    append(
        "This plan was just made for the user. Write to them in $language, in plain text with no titles, labels or markdown:\n" +
            "First one paragraph of 2 sentences: what the plan is for and what each workout trains.\n" +
            "Then the guidelines above in the same order, one per line, each line starting with \"- \". " +
            "One or two short sentences each, in your own words but with the same meaning, names and numbers. " +
            "Do not add other guidelines, and do not say how many days a week to train. " +
            "Write the names of the exercises as they are."
    )
}

private fun range(values: List<Int>) =
    if (values.isEmpty()) "0" else if (values.min() == values.max()) "${values.min()}" else "${values.min()}-${values.max()}"

/**
 * The most useful sentence of the description of an exercise, in any language: the first one is
 * how to get in position, and the longest of the others is the one with what to pay attention to.
 * The model repeats the whole description when it is asked to choose.
 */
fun techniqueTip(description: String): String {
    val sentences = SENTENCE_END.split(description.trim()).map { it.trim() }.filter { it.isNotEmpty() }
    return sentences.drop(1).maxByOrNull { it.length } ?: sentences.firstOrNull().orEmpty()
}

private val SENTENCE_END = Regex("(?<=[.!?؟])\\s+|(?<=[。！？।])\\s*")

private fun planGuidelines(
    workouts: List<CoachPlanWorkout>,
    goal: WorkoutPlanGoal?,
    level: WorkoutPlanDifficulty?
): List<String> = buildList {
    val exercises = workouts.flatMap { it.exercises }
    // the first exercises are the heaviest ones
    val mains = workouts.mapNotNull { it.exercises.firstOrNull() }.distinctBy { it.name }
    if (mains.isEmpty()) return@buildList
    val main = mains.first()

    if (level == WorkoutPlanDifficulty.BEGINNER) {
        add("Start with weights light enough to finish each set feeling able to do 2 or 3 more reps.")
    }
    add(
        when (goal) {
            WorkoutPlanGoal.ENDURANCE, WorkoutPlanGoal.CARDIO ->
                "When all the sets of an exercise feel easy, first do a few more reps, and only later add weight."
            WorkoutPlanGoal.STRENGTH ->
                "When all the planned reps of an exercise like ${main.name} are done with good technique, add the smallest possible amount of weight in the next workout that includes it."
            else ->
                "When all the planned reps of an exercise like ${main.name} are done with good technique, add a little weight in the next workout that includes it."
        }
    )
    add(
        "Warm up at the start of each workout, with 2 or 3 easier sets of its first exercise (${mains.joinToString(", ") { it.name }})."
    )
    val rests = exercises.filter { it.supersetWith == null }.flatMap { it.rest }.filter { it > 0 }
    if (rests.isNotEmpty()) {
        add(
            if (rests.min() == rests.max()) "Rest ${rests.max()} seconds between the sets, do not cut it short."
            else "Rest from ${rests.min()} to ${rests.max()} seconds between the sets, the longest ones are for the heaviest exercises like " +
                "${exercises.filter { it.supersetWith == null }.maxBy { it.rest.maxOrNull() ?: 0 }.name}."
        )
    }
    exercises.firstOrNull { it.supersetWith != null }?.let {
        add("Some exercises are paired in supersets, e.g. ${it.name} and ${it.supersetWith}. Do one set of each back to back, then rest.")
    }
    // the tips the model comes up with on its own are often wrong
    exercises.firstOrNull { it.description.isNotBlank() }?.let {
        add("One technique tip for ${it.name}: \"${techniqueTip(it.description)}\"")
    }
    // the muscles of the workouts that follow each other, the cycle repeats
    val overlap = workouts.indices.any { i ->
        val muscles = workouts[i].muscles
        val next = workouts[(i + 1) % workouts.size].muscles
        muscles.isNotEmpty() && muscles.count { it in next } * 2 >= muscles.size
    }
    if (workouts.all { it.muscles.isNotEmpty() }) {
        add(
            if (overlap) "Workouts in a row train the same muscles, so leave at least one day of rest between them."
            else "Each workout trains different muscles, so they can be done on days in a row. Take a day of rest when still sore."
        )
    }
}

/**
 * Summary and guidelines of a plan, as parsed from [agdesigns.elevatefitness.data.db.entity.WorkoutPlan.aiSummary].
 */
data class PlanAiSummary(
    val summary: String,
    val guidelines: List<String>
)

/**
 * [answer] without what comes after the first [expected] guidelines and an empty line: small models
 * can write the whole list (or even the plan) again, up to the token limit.
 */
fun dropRepeatedList(answer: String, expected: Int): String {
    var guidelines = 0
    val kept = mutableListOf<String>()
    for (line in answer.trim().lines()) {
        if (line.isBlank() && guidelines >= expected) break
        if (BULLET.containsMatchIn(line.withoutMarkdown())) guidelines++
        kept.add(line)
    }
    return kept.joinToString("\n")
}

/** Guidelines missing, added or written twice in the answer to a prompt that asked for [expected]. */
fun planSummaryProblems(answer: String, expected: Int): Int {
    val guidelines = parsePlanAiSummary(answer).guidelines
    val repeated = guidelines.indices.count { i ->
        (0 until i).any { j ->
            val shortest = minOf(guidelines[i].length, guidelines[j].length)
            longestCommonPart(guidelines[i], guidelines[j]) * 2 > shortest
        }
    }
    return abs(guidelines.size - expected) + repeated
}

private fun longestCommonPart(a: String, b: String): Int {
    var longest = 0
    var previous = IntArray(b.length + 1)
    for (x in a) {
        val current = IntArray(b.length + 1)
        for (j in b.indices) if (x == b[j]) {
            current[j + 1] = previous[j] + 1
            longest = maxOf(longest, current[j + 1])
        }
        previous = current
    }
    return longest
}

private val BULLET = Regex("^(?:[-*•–·・]+\\s*|\\p{Nd}{1,2}(?:[.)]\\s+|[．、]\\s*))")
// "SUMMARY: ...", or its translation (the model used to be asked for labels, and translated them)
private val LABEL = Regex("^(\\p{Lu}[\\p{Lu}\\p{M} ]{2,30})[:：]\\s*(.*)$")

private fun String.withoutMarkdown() = replace("**", "").replace("__", "").trim().trimStart('#').trim()

/**
 * Parses the model output stored in the plan: a paragraph followed by a list. It only looks at the
 * structure, as the text can be in any language.
 */
fun parsePlanAiSummary(raw: String): PlanAiSummary {
    val summary = mutableListOf<String>()
    val guidelines = mutableListOf<String>()
    var inGuidelines = false
    raw.lineSequence().map { it.withoutMarkdown() }.filter { it.isNotEmpty() }.forEach { line ->
        val bullet = BULLET.find(line)
        val label = LABEL.find(line)
        when {
            bullet != null -> {
                val content = line.substring(bullet.range.last + 1).trim()
                if (content.isNotEmpty()) guidelines.add(content)
                inGuidelines = true
            }
            // a title on its own line
            label?.groupValues?.get(2)?.isEmpty() == true ||
                (line.length <= 40 && (line.endsWith(':') || line.endsWith('：'))) ->
                inGuidelines = inGuidelines || summary.isNotEmpty()
            else -> {
                if (label != null && summary.isNotEmpty()) inGuidelines = true
                (if (inGuidelines) guidelines else summary).add(label?.groupValues?.get(2) ?: line)
            }
        }
    }
    return PlanAiSummary(summary.joinToString(" "), guidelines)
}

/**
 * The summary of a plan while the model is still writing the answer, null if there is none yet.
 * The guidelines are left out: they are only checked once the answer is complete.
 */
fun partialPlanSummary(partial: String): String? {
    // the last line may be the start of a guideline that does not look like one yet (e.g. "1")
    val complete = parsePlanAiSummary(partial.substringBeforeLast('\n', "")).summary
    return complete.ifBlank { parsePlanAiSummary(partial).summary }.ifBlank { null }
}

/** The workout recap as written by the model, without any markdown it added anyway. */
fun cleanWorkoutAiSummary(raw: String): String =
    raw.lineSequence()
        .map { it.withoutMarkdown().trimStart('-', '*', '•').trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")

/** Drops the unfinished sentence at the end of an answer cut at the token limit. */
fun dropUnfinishedSentence(text: String): String {
    val end = text.indices.lastOrNull { i ->
        text[i] in "。！？।" || (text[i] in ".!?؟…" && (i == text.lastIndex || text[i + 1].isWhitespace()))
    }
    return if (end == null) text else text.substring(0, end + 1)
}

private val NUMBER = Regex("\\p{Nd}+(?:[.,'’\u00a0\u202f\u066b\u066c]\\p{Nd}+)*")
private val SPACED_THOUSANDS = Regex("\\p{Nd}{1,3}(?: \\p{Nd}{3})+(?!\\p{Nd})")

private fun asciiDigits(number: String) =
    number.filter { it.isDigit() }.map { Character.digit(it, 10) }.joinToString("")

/**
 * Numbers in [text] that are not in [source], i.e. made up. Digits of any script and any grouping
 * and decimal separators are accepted, as well as dropping the decimals.
 */
fun madeUpNumbers(text: String, source: String): Set<String> {
    val known = buildSet {
        NUMBER.findAll(source).forEach { match ->
            add(asciiDigits(match.value))
            // without decimals, rounded down or up (three digits are thousands instead)
            val separator = match.value.indexOfLast { !it.isDigit() }
            if (separator > 0 && match.value.length - separator - 1 < 3) {
                val integer = asciiDigits(match.value.substring(0, separator))
                add(integer)
                integer.toLongOrNull()?.let { add("${it + 1}") }
            }
        }
        SPACED_THOUSANDS.findAll(source).forEach { add(asciiDigits(it.value)) }
    }
    val joined = SPACED_THOUSANDS.replace(text) {
        if (asciiDigits(it.value) in known) " " else it.value
    }
    return NUMBER.findAll(joined).map { it.value }
        // "one or two more" is not made up
        .filter { asciiDigits(it) !in known && (asciiDigits(it).toLongOrNull() ?: 0) > 2 }
        .toSet()
}

/** Name of the language for the prompt, with the region or script where it changes how it is written. */
fun languageName(locale: Locale): String {
    val name = if (locale.language in setOf("zh", "pt", "sr")) locale.getDisplayName(Locale.ENGLISH)
        else locale.getDisplayLanguage(Locale.ENGLISH)
    return name.ifBlank { "English" }
}
