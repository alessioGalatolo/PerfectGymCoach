package agdesigns.elevatefitness.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AiCoachTest {
    private fun sets(weight: Float, vararg reps: Int) = reps.map { CoachSet(it, weight, weight) }

    private fun exercise(today: List<CoachSet>, vararg previous: List<CoachSet>, name: String = "Squat") =
        CoachExercise(name, durationBased = false, weightNote = "", today = today, previous = previous.toList())

    private fun workout(vararg exercises: CoachExercise, effort: Int? = null, daysSincePrevious: Long? = 3) = CoachWorkout(
        name = "Legs", minutes = 60, volume = 1000.0, effort = effort, exercises = exercises.toList(),
        records = emptyList(), lastVolume = 1000.0, lastDaysAgo = 7, daysSincePreviousWorkout = daysSincePrevious,
        workoutsLastFourWeeks = 8, workoutsFourWeeksBefore = 8
    )

    private fun prompt(workout: CoachWorkout) =
        workoutRecapPrompt(workout, "Italian", 2, { "$it kg" }, { "$it kg" })

    @Test
    fun sessionsAreCompared() {
        val before = sets(100f, 8, 8, 8)
        assertEquals(CoachOutcome.BETTER, compareSessions(before, sets(105f, 8, 8, 8)))
        assertEquals(CoachOutcome.WORSE, compareSessions(before, sets(90f, 8, 8, 8)))
        assertEquals(CoachOutcome.SAME, compareSessions(before, before))
        // same best set, fewer reps in the others
        assertEquals(CoachOutcome.WORSE, compareSessions(before, sets(100f, 8, 7, 6)))
        // body weight, then with some weight added
        assertEquals(CoachOutcome.BETTER, compareSessions(sets(0f, 10, 10), sets(5f, 8, 8)))
        assertEquals(CoachOutcome.BETTER, compareSessions(sets(0f, 8, 8), sets(0f, 9, 8)))
        assertEquals(CoachOutcome.NEW, exercise(before).outcome)
    }

    @Test
    fun stalledSessionsStopAtTheFirstDifferentOne() {
        val same = sets(100f, 8, 8)
        assertEquals(3, exercise(same, same, sets(90f, 8, 8), same, same).stalledSessions)
        assertEquals(1, exercise(same, sets(90f, 8, 8)).stalledSessions)
    }

    @Test
    fun weightIsNotAddedWhenThingsGotWorse() {
        val worse = exercise(sets(90f, 6, 5, 4), sets(105f, 6, 6, 6))
        val afterBreak = nextTimeAdvice(workout(worse, effort = 90, daysSincePrevious = 22))
        assertTrue(afterBreak, afterBreak.startsWith("repeat today's weights"))
        for (effort in listOf(null, 40, 90)) {
            val advice = nextTimeAdvice(workout(worse, effort = effort))
            assertTrue(advice, advice.startsWith("do not add weight to Squat"))
        }
    }

    @Test
    fun stalledExercisesGetASmallStep() {
        val same = sets(60f, 10, 10)
        val advice = nextTimeAdvice(workout(exercise(same, same, same, same), effort = 40))
        assertTrue(advice, advice.startsWith("add the smallest possible amount of weight to Squat"))
        val reps = sets(0f, 8, 7)
        val bodyWeight = nextTimeAdvice(workout(exercise(reps, reps, reps, name = "Pull-up")))
        assertTrue(bodyWeight, bodyWeight.startsWith("try to do one more rep in each set of Pull-up"))
    }

    @Test
    fun promptsOnlyTalkAboutWhatIsKnown() {
        val first = prompt(workout(exercise(sets(40f, 10, 10)), daysSincePrevious = null))
        assertTrue(first.contains("very first workout"))
        assertFalse(first.contains("## Training rhythm"))
        assertFalse(first.contains("effort"))
        val afterBreak = prompt(workout(exercise(sets(90f, 6)  , sets(100f, 6)), daysSincePrevious = 22))
        assertTrue(afterBreak.contains("normal after a break of 22 days"))
        assertTrue(afterBreak.contains("weight down from 100.0 kg to 90.0 kg, with the same number of reps"))
        assertFalse(afterBreak.contains("## Training rhythm"))
    }

    @Test
    fun planSummaryIsParsedInAnyLanguage() {
        val plain = parsePlanAiSummary("Ein Plan für Kraft.\n\n- Erste Regel: langsam.\n- Zweite Regel.")
        assertEquals(PlanAiSummary("Ein Plan für Kraft.", listOf("Erste Regel: langsam.", "Zweite Regel.")), plain)
        val japanese = parsePlanAiSummary("筋力のための計画です。\n・ゆっくり始める。\n・休む。")
        assertEquals(PlanAiSummary("筋力のための計画です。", listOf("ゆっくり始める。", "休む。")), japanese)
        val numbered = parsePlanAiSummary("A plan.\n1. First.\n2) Second.")
        assertEquals(listOf("First.", "Second."), numbered.guidelines)
    }

    @Test
    fun storedPlanSummariesWithLabelsAreParsed() {
        val expected = PlanAiSummary("Un piano.", listOf("Primo.", "Secondo."))
        assertEquals(expected, parsePlanAiSummary("SUMMARY: Un piano.\n\nGUIDELINES:\n- Primo.\n- Secondo."))
        assertEquals(expected, parsePlanAiSummary("RIEPILOGO: Un piano.\nLINEE GUIDA:\n- Primo.\n- Secondo."))
        assertEquals(expected, parsePlanAiSummary("**SUMMARY:** Un piano.\n**GUIDELINES:**\nPrimo.\nSecondo."))
        assertEquals(expected, parsePlanAiSummary("## Riepilogo:\nUn piano.\n## Linee guida:\n* Primo.\n* Secondo."))
    }

    @Test
    fun summaryIsShownWhileItIsWritten() {
        assertEquals(null, partialPlanSummary(""))
        assertEquals("A plan for", partialPlanSummary("A plan for"))
        assertEquals("A plan.", partialPlanSummary("A plan.\n\n"))
        // not a guideline yet
        assertEquals("A plan.", partialPlanSummary("A plan.\n1"))
        assertEquals("A plan.", partialPlanSummary("A plan.\n\n- First.\n- Sec"))
        assertEquals("Un piano", partialPlanSummary("## Riepilogo:\nUn piano"))
        assertEquals(null, partialPlanSummary("- First.\n- Sec"))
    }

    @Test
    fun madeUpNumbersAreFoundInAnyScript() {
        val source = "4,360 kg, 101.3 kg, 8 reps, 22 days"
        assertEquals(emptySet<String>(), madeUpNumbers("4.360 kg e 101,3 kg, 8 ripetizioni", source))
        assertEquals(emptySet<String>(), madeUpNumbers("4\u202f360 kg, 4 360 kg, 101 kg", source))
        assertEquals(emptySet<String>(), madeUpNumbers("٤٬٣٦٠ كجم، ٢٢ يومًا", source))
        assertEquals(emptySet<String>(), madeUpNumbers("one or 2 more", source))
        assertEquals(setOf("48"), madeUpNumbers("rest 48 hours after 8 reps", source))
        assertEquals(setOf("4.500"), madeUpNumbers("4.500 kg", source))
    }

    @Test
    fun unfinishedSentencesAreDropped() {
        assertEquals("Well done. You lifted 101.3 kg!", dropUnfinishedSentence("Well done. You lifted 101.3 kg! Next time tr"))
        assertEquals("よくできました。", dropUnfinishedSentence("よくできました。次は"))
        assertEquals("no end", dropUnfinishedSentence("no end"))
    }

    @Test
    fun techniqueTipIsOneSentence() {
        val tip = "Lower the bar slowly to your chest, keeping your elbows tucked in."
        assertEquals(tip, techniqueTip("Lie on a bench with the barbell racked above your chest, feet flat on the ground. $tip Press it up."))
        assertEquals("ゆっくりと胸まで下ろします。", techniqueTip("ベンチに横になります。ゆっくりと胸まで下ろします。押し上げます。"))
        assertEquals("Only this", techniqueTip("Only this"))
        assertEquals("", techniqueTip(" "))
    }

    @Test
    fun missingAndRepeatedGuidelinesAreFound() {
        val rest = "- Rest 90 seconds between the sets."
        val tip = "- Focus on keeping your chest engaged when doing the bench press."
        assertEquals(0, planSummaryProblems("A plan.\n$rest\n$tip", 2))
        assertEquals(1, planSummaryProblems("A plan.\n$rest", 2))
        assertEquals(1, planSummaryProblems("A plan.\n$tip\n- For the bench press, focus on keeping your chest engaged.", 2))
        assertEquals(2, planSummaryProblems("A plan with no guidelines.", 2))
    }

    @Test
    fun repeatedListsAreDropped() {
        val list = "A plan.\n\n- Rest a minute.\n- Warm up first."
        assertEquals(list, dropRepeatedList("$list\n\n\n- Warm up first.\n- Rest a minute.", 2))
        // the plan written again
        assertEquals(list, dropRepeatedList("$list\n\nWorkout 1, Chest:\n- Chest press: 4 x 8 reps", 2))
        assertEquals(list, dropRepeatedList(list, 2))
        // these are still problems: a list that is too short, or with one more guideline
        assertEquals(1, planSummaryProblems(dropRepeatedList(list, 3), 3))
        assertEquals(1, planSummaryProblems(dropRepeatedList("$list\n- Drink some water.", 2), 2))
    }

    @Test
    fun languagesAreNamedWithTheirVariant() {
        assertEquals("Italian", languageName(Locale.ITALY))
        assertEquals("Portuguese (Brazil)", languageName(Locale.forLanguageTag("pt-BR")))
        assertTrue(languageName(Locale.TRADITIONAL_CHINESE).contains("Chinese"))
    }
}
