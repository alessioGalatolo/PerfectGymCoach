package agdesigns.elevatefitness.utils

import agdesigns.elevatefitness.R
import agdesigns.elevatefitness.data.db.entity.*
import agdesigns.elevatefitness.shared.R as sharedR
import androidx.annotation.DrawableRes

/*
 * String and image resources of the entities, which only hold the keys: this keeps the entities
 * (and the logic using them) free of Android resources.
 */

val Exercise.nameResource: Int
    get() = getNameDescriptionResource(nameResKey)

val Exercise.imageResource: Int
    get() = getImageResource(imageResKey)

val Exercise.descriptionResource: Int
    get() = getNameDescriptionResource(descriptionResKey)

val Exercise.variationsResource: List<Int>
    get() = getVariations(variationsResKeys)

val Exercise.Muscle.imageRes: Int
    get() = when (this) {
        Exercise.Muscle.EVERYTHING -> R.drawable.full_body
        Exercise.Muscle.ABS -> R.drawable.abs
        Exercise.Muscle.BACK -> R.drawable.back
        Exercise.Muscle.BICEPS -> R.drawable.biceps
        Exercise.Muscle.CALVES -> R.drawable.calves
        Exercise.Muscle.CHEST -> R.drawable.chest
        Exercise.Muscle.GLUTES -> R.drawable.glutes
        Exercise.Muscle.HAMSTRINGS -> R.drawable.hamstrings
        Exercise.Muscle.QUADRICEPS -> R.drawable.quadriceps
        Exercise.Muscle.SHOULDERS -> R.drawable.shoulders
        Exercise.Muscle.TRICEPS -> R.drawable.triceps
    }

val Exercise.Muscle.muscleNameResource: Int
    get() = getMuscleResource(muscleResKey)

val Exercise.ExerciseDifficulty.difficultyResource: Int
    get() = when (this) {
        Exercise.ExerciseDifficulty.BEGINNER -> R.string.difficulties_beginner
        Exercise.ExerciseDifficulty.INTERMEDIATE -> R.string.difficulties_intermediate
        Exercise.ExerciseDifficulty.ADVANCED -> R.string.difficulties_advanced
    }

val ExerciseRecord.variationResource: Int
    get() = getVariation(variationResKey)

val ExerciseRecordAndEquipment.variationResource: Int
    get() = getVariation(variationResKey)

val ExerciseRecordAndInfo.nameResource: Int
    get() = getNameDescriptionResource(nameResKey)

val ExerciseRecordAndInfo.imageResource: Int
    get() = getImageResource(imageResKey)

val ExerciseRecordAndInfo.variationResource: Int
    get() = getVariation(variationResKey)

val ProgramExercise.variationResource: Int
    get() = getVariation(variationResKey)

val ProgramExerciseAndInfo.nameResource: Int
    get() = getNameDescriptionResource(nameResKey)

val ProgramExerciseAndInfo.descriptionResource: Int
    get() = getNameDescriptionResource(descriptionResKey)

val ProgramExerciseAndInfo.variationResource: Int
    get() = getVariation(variationResKey)

val ProgramExerciseAndInfo.imageResource: Int
    get() = getImageResource(imageResKey)

val WorkoutExercise.nameResource: Int
    get() = getNameDescriptionResource(nameResKey)

val WorkoutExercise.descriptionResource: Int
    get() = getNameDescriptionResource(descriptionResKey)

val WorkoutExercise.variationResource: Int
    get() = getVariation(variationResKey)

val WorkoutExercise.imageResource: Int
    get() = getImageResource(imageResKey)

val Sex.displayRes: Int
    get() = when (this) {
        Sex.MALE -> R.string.sexes_male
        Sex.FEMALE -> R.string.sexes_female
        Sex.OTHER -> R.string.sexes_other
    }

val Theme.displayRes: Int
    get() = when (this) {
        Theme.SYSTEM -> R.string.themes_system
        Theme.LIGHT -> R.string.themes_light
        Theme.DARK -> R.string.themes_dark
    }

val WorkoutRecord.WorkoutIntensity.descriptionResource: Int
    get() = when (this) {
        WorkoutRecord.WorkoutIntensity.HIGH_INTENSITY -> R.string.intensities_high
        WorkoutRecord.WorkoutIntensity.NORMAL_INTENSITY -> R.string.intensities_medium
        WorkoutRecord.WorkoutIntensity.LOW_INTENSITY -> R.string.intensities_low
    }

val AchievementType.titleResource: Int
    get() = when (this) {
        AchievementType.HEAVIEST_WEIGHT -> R.string.achievement_heaviest_weight
        AchievementType.ESTIMATED_ONE_REP_MAX -> R.string.achievement_one_rep_max
        AchievementType.REP_RECORD -> R.string.achievement_rep_record
        AchievementType.EXERCISE_VOLUME -> R.string.achievement_exercise_volume
        AchievementType.LONGEST_DURATION -> R.string.achievement_longest_duration
        AchievementType.WORKOUT_VOLUME -> R.string.achievement_workout_volume
        AchievementType.PROGRAM_VOLUME -> R.string.achievement_program_volume
        AchievementType.WORKOUT_COUNT -> R.string.achievement_workout_count
        AchievementType.LIFETIME_VOLUME -> R.string.achievement_lifetime_volume
        AchievementType.LONGEST_STREAK -> R.string.achievement_longest_streak
    }

val WorkoutAchievementAndInfo.nameResource: Int
    get() = getNameDescriptionResource(nameResKey ?: "")

@get:DrawableRes
val AchievementType.icon: Int
    get() = when (this) {
        AchievementType.HEAVIEST_WEIGHT -> sharedR.drawable.ic_fitness_center
        AchievementType.ESTIMATED_ONE_REP_MAX -> sharedR.drawable.ic_trending_up
        AchievementType.REP_RECORD -> sharedR.drawable.ic_repeat
        AchievementType.EXERCISE_VOLUME -> sharedR.drawable.ic_layers
        AchievementType.LONGEST_DURATION -> sharedR.drawable.ic_timer
        AchievementType.WORKOUT_VOLUME -> sharedR.drawable.ic_trophy
        AchievementType.PROGRAM_VOLUME -> sharedR.drawable.ic_military_tech
        AchievementType.WORKOUT_COUNT -> sharedR.drawable.ic_workspace_premium
        AchievementType.LIFETIME_VOLUME -> sharedR.drawable.ic_all_inclusive
        AchievementType.LONGEST_STREAK -> sharedR.drawable.ic_whatshot
    }

val WorkoutPlanGoal.descResource: Int
    get() = when (this) {
        WorkoutPlanGoal.HYPERTROPHY -> R.string.goals_hypertrophy_desc
        WorkoutPlanGoal.STRENGTH -> R.string.goals_strength_desc
        WorkoutPlanGoal.ENDURANCE -> R.string.goals_endurance_desc
        WorkoutPlanGoal.CARDIO -> R.string.goals_cardio_desc
    }

val WorkoutPlanGoal.goalResource: Int
    get() = when (this) {
        WorkoutPlanGoal.HYPERTROPHY -> R.string.goals_hypertrophy
        WorkoutPlanGoal.STRENGTH -> R.string.goals_strength
        WorkoutPlanGoal.ENDURANCE -> R.string.goals_endurance
        WorkoutPlanGoal.CARDIO -> R.string.goals_cardio
    }

val WorkoutPlanDifficulty.expertiseResource: Int
    get() = when (this) {
        WorkoutPlanDifficulty.BEGINNER -> R.string.plan_diff_beginner
        WorkoutPlanDifficulty.INTERMEDIATE -> R.string.plan_diff_intermediate
        WorkoutPlanDifficulty.ADVANCED -> R.string.plan_diff_advanced
        WorkoutPlanDifficulty.AUTO -> R.string.plan_diff_guess
    }

val WorkoutPlanSplit.splitResource: Int
    get() = when (this) {
        WorkoutPlanSplit.FULL_BODY -> R.string.splits_fullbody
        WorkoutPlanSplit.PPL -> R.string.splits_bro
        WorkoutPlanSplit.UPPER_LOWER -> R.string.splits_upper_lower
        WorkoutPlanSplit.BRO -> R.string.splits_gainz
        WorkoutPlanSplit.AUTO -> R.string.splits_auto
        WorkoutPlanSplit.CUSTOM -> R.string.splits_custom
    }

fun getImageResource(name: String): Int = when(name) {
    "ab_machine" -> R.drawable.ab_machine
    "ab_roller" -> R.drawable.ab_roller
    "abduction_machine" -> R.drawable.abduction_machine
    "back_lever" -> R.drawable.back_lever
    "barbell_bench_close_grip" -> R.drawable.barbell_bench_close_grip
    "barbell_clean" -> R.drawable.barbell_clean
    "barbell_curl" -> R.drawable.barbell_curl
    "barbell_hip_thrust" -> R.drawable.barbell_hip_thrust
    "barbell_lunge" -> R.drawable.barbell_lunge
    "barbell_row" -> R.drawable.barbell_row
    "barbell_shrug" -> R.drawable.barbell_shrug
    "barbell_skull_crusher" -> R.drawable.barbell_skull_crusher
    "barbell_squat" -> R.drawable.barbell_squat
    "barbell_tbar" -> R.drawable.barbell_tbar
    "bench_dip" -> R.drawable.bench_dip
    "bench_press" -> R.drawable.bench_press
    "biceps_machine" -> R.drawable.biceps_machine
    "cable_crossover" -> R.drawable.cable_crossover
    "cable_curl" -> R.drawable.cable_curl
    "cable_delt_fly" -> R.drawable.cable_delt_fly
    "cable_face_pull" -> R.drawable.cable_face_pull
    "cable_hip_abduction" -> R.drawable.cable_hip_abduction
    "cable_overhead_triceps" -> R.drawable.cable_overhead_triceps
    "cable_pullover" -> R.drawable.cable_pullover
    "cable_pushdown" -> R.drawable.cable_pushdown
    "cable_row" -> R.drawable.cable_row
    "cable_shoulder_press" -> R.drawable.cable_shoulder_press
    "cable_side_raise" -> R.drawable.cable_side_raise
    "calf" -> R.drawable.calf
    "calves_machine" -> R.drawable.calves_machine
    "calves_raises" -> R.drawable.calves_raises
    "chest_dip" -> R.drawable.chest_dip
    "chest_press" -> R.drawable.chest_press
    "chin_up" -> R.drawable.chin_up
    "clean_press" -> R.drawable.clean_press
    "concentration_curl" -> R.drawable.concentration_curl
    "crunch" -> R.drawable.crunch
    "deadlift" -> R.drawable.deadlift
    "dragon_flag" -> R.drawable.dragon_flag
    "dumbbell_bench_press" -> R.drawable.dumbbell_bench_press
    "dumbbell_curl" -> R.drawable.dumbbell_curl
    "dumbbell_deadlift" -> R.drawable.dumbbell_deadlift
    "dumbbell_front_raise" -> R.drawable.dumbbell_front_raise
    "dumbbell_lunge" -> R.drawable.dumbbell_lunge
    "dumbbell_pullover" -> R.drawable.dumbbell_pullover
    "dumbbell_row" -> R.drawable.dumbbell_row
    "dumbbell_row_standing" -> R.drawable.dumbbell_row_standing
    "dumbbell_shoulder_press" -> R.drawable.dumbbell_shoulder_press
    "dumbbell_shrug" -> R.drawable.dumbbell_shrug
    "dumbbell_side_raise" -> R.drawable.dumbbell_side_raise
    "dumbbell_skull_crusher" -> R.drawable.dumbbell_skull_crusher
    "dumbbell_split_squat" -> R.drawable.dumbbell_split_squat
    "dumbbell_triceps_close_grip" -> R.drawable.dumbbell_triceps_close_grip
    "dumbbell_triceps_extension" -> R.drawable.dumbbell_triceps_extension
    "dumbbell_upright_row" -> R.drawable.dumbbell_upright_row
    "front_lever" -> R.drawable.front_lever
    "generic_barbell" -> R.drawable.generic_barbell
    "generic_cable" -> R.drawable.generic_cable
    "generic_dumbbell" -> R.drawable.generic_dumbbell
    "generic_machine" -> R.drawable.generic_machine
    "glutes_cable" -> R.drawable.glutes_cable
    "glutes_machine" -> R.drawable.glutes_machine
    "goblet_squat" -> R.drawable.goblet_squat
    "hack_squat_machine" -> R.drawable.hack_squat_machine
    "headstand_push_up" -> R.drawable.headstand_push_up
    "hyperextensions" -> R.drawable.hyperextensions
    "incline_bench_press" -> R.drawable.incline_bench_press
    "knee_raises" -> R.drawable.knee_raises
    "lat_pulldown" -> R.drawable.lat_pulldown
    "leg_extension" -> R.drawable.leg_extension
    "leg_machine" -> R.drawable.leg_machine
    "leg_press" -> R.drawable.leg_press
    "leg_raises" -> R.drawable.leg_raises
    "lunge" -> R.drawable.lunge
    "machine_fly" -> R.drawable.machine_fly
    "machine_shoulder_press" -> R.drawable.machine_shoulder_press
    "muscle_up" -> R.drawable.muscle_up
    "planche" -> R.drawable.planche
    "plank" -> R.drawable.plank
    "pull_up" -> R.drawable.pull_up
    "push_up" -> R.drawable.push_up
    "romanian_deadlift" -> R.drawable.romanian_deadlift
    "rope_climb" -> R.drawable.rope_climb
    "row_machine" -> R.drawable.row_machine
    "russian_twist" -> R.drawable.russian_twist
    "scott_barbell" -> R.drawable.scott_barbell
    "scott_dumbbell" -> R.drawable.scott_dumbbell
    "shoulder_press" -> R.drawable.shoulder_press
    "side_crunch" -> R.drawable.side_crunch
    "side_plank" -> R.drawable.side_plank
    "side_raise" -> R.drawable.side_raise
    "split_squat" -> R.drawable.split_squat
    "sit_ups" -> R.drawable.sit_ups
    "squat" -> R.drawable.squat
    "step_ups" -> R.drawable.step_ups
    "step_ups_better" -> R.drawable.step_ups_better
    "sumo_deadlift" -> R.drawable.sumo_deadlift
    "vertical_traction" -> R.drawable.vertical_traction
    "wide_pull_up" -> R.drawable.wide_pull_up
    else -> R.drawable.finish_workout
}

fun getNameDescriptionResource(key: String): Int = when (key) {
    "exercise_bench_press_name" -> R.string.exercise_bench_press_name
    "exercise_bench_press_description" -> R.string.exercise_bench_press_description
    "exercise_incline_bench_press_name" -> R.string.exercise_incline_bench_press_name
    "exercise_incline_bench_press_description" -> R.string.exercise_incline_bench_press_description
    "exercise_decline_bench_press_name" -> R.string.exercise_decline_bench_press_name
    "exercise_decline_bench_press_description" -> R.string.exercise_decline_bench_press_description
    "exercise_cable_crossover_name" -> R.string.exercise_cable_crossover_name
    "exercise_cable_crossover_description" -> R.string.exercise_cable_crossover_description
    "exercise_cable_glute_kickback_name" -> R.string.exercise_cable_glute_kickback_name
    "exercise_cable_glute_kickback_description" -> R.string.exercise_cable_glute_kickback_description
    "exercise_cable_hip_abduction_name" -> R.string.exercise_cable_hip_abduction_name
    "exercise_cable_hip_abduction_description" -> R.string.exercise_cable_hip_abduction_description
    "exercise_chest_dip_name" -> R.string.exercise_chest_dip_name
    "exercise_chest_dip_description" -> R.string.exercise_chest_dip_description
    "exercise_push_up_name" -> R.string.exercise_push_up_name
    "exercise_push_up_description" -> R.string.exercise_push_up_description
    "exercise_chest_press_name" -> R.string.exercise_chest_press_name
    "exercise_chest_press_description" -> R.string.exercise_chest_press_description
    "exercise_machine_fly_name" -> R.string.exercise_machine_fly_name
    "exercise_machine_fly_description" -> R.string.exercise_machine_fly_description
    "exercise_dumbbell_bench_press_name" -> R.string.exercise_dumbbell_bench_press_name
    "exercise_dumbbell_bench_press_description" -> R.string.exercise_dumbbell_bench_press_description
    "exercise_dumbbell_fly_name" -> R.string.exercise_dumbbell_fly_name
    "exercise_dumbbell_fly_description" -> R.string.exercise_dumbbell_fly_description
    "exercise_pullover_name" -> R.string.exercise_pullover_name
    "exercise_pullover_description" -> R.string.exercise_pullover_description
    "exercise_deadlift_name" -> R.string.exercise_deadlift_name
    "exercise_deadlift_description" -> R.string.exercise_deadlift_description
    "exercise_sumo_deadlift_name" -> R.string.exercise_sumo_deadlift_name
    "exercise_sumo_deadlift_description" -> R.string.exercise_sumo_deadlift_description
    "exercise_barbell_shrug_name" -> R.string.exercise_barbell_shrug_name
    "exercise_barbell_shrug_description" -> R.string.exercise_barbell_shrug_description
    "exercise_barbell_row_name" -> R.string.exercise_barbell_row_name
    "exercise_barbell_row_description" -> R.string.exercise_barbell_row_description
    "exercise_barbell_tbar_row_name" -> R.string.exercise_barbell_tbar_row_name
    "exercise_barbell_tbar_row_description" -> R.string.exercise_barbell_tbar_row_description
    "exercise_barbell_upright_row_name" -> R.string.exercise_barbell_upright_row_name
    "exercise_barbell_upright_row_description" -> R.string.exercise_barbell_upright_row_description
    "exercise_cable_row_name" -> R.string.exercise_cable_row_name
    "exercise_cable_row_description" -> R.string.exercise_cable_row_description
    "exercise_cable_pullover_name" -> R.string.exercise_cable_pullover_name
    "exercise_cable_pullover_description" -> R.string.exercise_cable_pullover_description
    "exercise_cable_upright_row_name" -> R.string.exercise_cable_upright_row_name
    "exercise_cable_upright_row_description" -> R.string.exercise_cable_upright_row_description
    "exercise_pullup_name" -> R.string.exercise_pullup_name
    "exercise_pullup_description" -> R.string.exercise_pullup_description
    "exercise_wide_grip_pullup_name" -> R.string.exercise_wide_grip_pullup_name
    "exercise_wide_grip_pullup_description" -> R.string.exercise_wide_grip_pullup_description
    "exercise_chinup_name" -> R.string.exercise_chinup_name
    "exercise_chinup_description" -> R.string.exercise_chinup_description
    "exercise_muscleup_name" -> R.string.exercise_muscleup_name
    "exercise_muscleup_description" -> R.string.exercise_muscleup_description
    "exercise_rope_climb_name" -> R.string.exercise_rope_climb_name
    "exercise_rope_climb_description" -> R.string.exercise_rope_climb_description
    "exercise_machine_row_name" -> R.string.exercise_machine_row_name
    "exercise_machine_row_description" -> R.string.exercise_machine_row_description
    "exercise_hyperextensions_name" -> R.string.exercise_hyperextensions_name
    "exercise_hyperextensions_description" -> R.string.exercise_hyperextensions_description
    "exercise_lat_pulldown_name" -> R.string.exercise_lat_pulldown_name
    "exercise_lat_pulldown_description" -> R.string.exercise_lat_pulldown_description
    "exercise_vertical_traction_name" -> R.string.exercise_vertical_traction_name
    "exercise_vertical_traction_description" -> R.string.exercise_vertical_traction_description
    "exercise_dumbbell_row_name" -> R.string.exercise_dumbbell_row_name
    "exercise_dumbbell_row_description" -> R.string.exercise_dumbbell_row_description
    "exercise_dumbbell_deadlift_name" -> R.string.exercise_dumbbell_deadlift_name
    "exercise_dumbbell_deadlift_description" -> R.string.exercise_dumbbell_deadlift_description
    "exercise_dumbbell_shrug_name" -> R.string.exercise_dumbbell_shrug_name
    "exercise_dumbbell_shrug_description" -> R.string.exercise_dumbbell_shrug_description
    "exercise_upright_dumbbell_row_name" -> R.string.exercise_upright_dumbbell_row_name
    "exercise_upright_dumbbell_row_description" -> R.string.exercise_upright_dumbbell_row_description
    "exercise_cable_crunch_name" -> R.string.exercise_cable_crunch_name
    "exercise_cable_crunch_desc" -> R.string.exercise_cable_crunch_desc
    "exercise_crunch_name" -> R.string.exercise_crunch_name
    "exercise_crunch_desc" -> R.string.exercise_crunch_desc
    "exercise_knee_raises_name" -> R.string.exercise_knee_raises_name
    "exercise_knee_raises_desc" -> R.string.exercise_knee_raises_desc
    "exercise_leg_raises_name" -> R.string.exercise_leg_raises_name
    "exercise_leg_raises_desc" -> R.string.exercise_leg_raises_desc
    "exercise_plank_name" -> R.string.exercise_plank_name
    "exercise_plank_desc" -> R.string.exercise_plank_desc
    "exercise_russian_twist_name" -> R.string.exercise_russian_twist_name
    "exercise_russian_twist_desc" -> R.string.exercise_russian_twist_desc
    "exercise_side_plank_name" -> R.string.exercise_side_plank_name
    "exercise_side_plank_desc" -> R.string.exercise_side_plank_desc
    "exercise_sit_ups_name" -> R.string.exercise_sit_ups_name
    "exercise_sit_ups_desc" -> R.string.exercise_sit_ups_desc
    "exercise_side_crunch_name" -> R.string.exercise_side_crunch_name
    "exercise_side_crunch_desc" -> R.string.exercise_side_crunch_desc
    "exercise_dragon_flag_name" -> R.string.exercise_dragon_flag_name
    "exercise_dragon_flag_desc" -> R.string.exercise_dragon_flag_desc
    "exercise_ab_roller_name" -> R.string.exercise_ab_roller_name
    "exercise_ab_roller_desc" -> R.string.exercise_ab_roller_desc
    "exercise_ab_machine_name" -> R.string.exercise_ab_machine_name
    "exercise_ab_machine_desc" -> R.string.exercise_ab_machine_desc
    "exercise_dumbbell_side_bend_name" -> R.string.exercise_dumbbell_side_bend_name
    "exercise_dumbbell_side_bend_desc" -> R.string.exercise_dumbbell_side_bend_desc
    "exercise_barbell_curl_name" -> R.string.exercise_barbell_curl_name
    "exercise_barbell_curl_description" -> R.string.exercise_barbell_curl_description
    "exercise_cable_curl_name" -> R.string.exercise_cable_curl_name
    "exercise_cable_curl_description" -> R.string.exercise_cable_curl_description
    "exercise_machine_biceps_curl_name" -> R.string.exercise_machine_biceps_curl_name
    "exercise_machine_biceps_curl_description" -> R.string.exercise_machine_biceps_curl_description
    "exercise_dumbbell_curl_name" -> R.string.exercise_dumbbell_curl_name
    "exercise_dumbbell_curl_description" -> R.string.exercise_dumbbell_curl_description
    "exercise_dumbbell_concentration_curl_name" -> R.string.exercise_dumbbell_concentration_curl_name
    "exercise_dumbbell_concentration_curl_description" -> R.string.exercise_dumbbell_concentration_curl_description
    "exercise_dumbbell_scott_curl_name" -> R.string.exercise_dumbbell_scott_curl_name
    "exercise_dumbbell_scott_curl_description" -> R.string.exercise_dumbbell_scott_curl_description
    "exercise_barbell_triceps_extensions_name" -> R.string.exercise_barbell_triceps_extensions_name
    "exercise_barbell_triceps_extensions_description" -> R.string.exercise_barbell_triceps_extensions_description
    "exercise_close_grip_bench_press_name" -> R.string.exercise_close_grip_bench_press_name
    "exercise_close_grip_bench_press_description" -> R.string.exercise_close_grip_bench_press_description
    "exercise_french_press_name" -> R.string.exercise_french_press_name
    "exercise_french_press_description" -> R.string.exercise_french_press_description
    "exercise_skull_crusher_name" -> R.string.exercise_skull_crusher_name
    "exercise_skull_crusher_description" -> R.string.exercise_skull_crusher_description
    "exercise_cable_skull_crusher_name" -> R.string.exercise_cable_skull_crusher_name
    "exercise_cable_skull_crusher_description" -> R.string.exercise_cable_skull_crusher_description
    "exercise_cable_pushdown_name" -> R.string.exercise_cable_pushdown_name
    "exercise_cable_pushdown_description" -> R.string.exercise_cable_pushdown_description
    "exercise_overhead_cable_triceps_extension_name" -> R.string.exercise_overhead_cable_triceps_extension_name
    "exercise_overhead_cable_triceps_extension_description" -> R.string.exercise_overhead_cable_triceps_extension_description
    "exercise_triceps_dip_name" -> R.string.exercise_triceps_dip_name
    "exercise_triceps_dip_description" -> R.string.exercise_triceps_dip_description
    "exercise_bench_dip_name" -> R.string.exercise_bench_dip_name
    "exercise_bench_dip_description" -> R.string.exercise_bench_dip_description
    "exercise_diamond_push_up_name" -> R.string.exercise_diamond_push_up_name
    "exercise_diamond_push_up_description" -> R.string.exercise_diamond_push_up_description
    "exercise_parallel_arms_push_up_name" -> R.string.exercise_parallel_arms_push_up_name
    "exercise_parallel_arms_push_up_description" -> R.string.exercise_parallel_arms_push_up_description
    "exercise_machine_triceps_extension_name" -> R.string.exercise_machine_triceps_extension_name
    "exercise_machine_triceps_extension_description" -> R.string.exercise_machine_triceps_extension_description
    "exercise_dumbbell_triceps_extensions_name" -> R.string.exercise_dumbbell_triceps_extensions_name
    "exercise_dumbbell_triceps_extensions_description" -> R.string.exercise_dumbbell_triceps_extensions_description
    "exercise_close_grip_dumbbell_bench_press_name" -> R.string.exercise_close_grip_dumbbell_bench_press_name
    "exercise_close_grip_dumbbell_bench_press_description" -> R.string.exercise_close_grip_dumbbell_bench_press_description
    "exercise_dumbbell_skull_crusher_name" -> R.string.exercise_dumbbell_skull_crusher_name
    "exercise_dumbbell_skull_crusher_description" -> R.string.exercise_dumbbell_skull_crusher_description
    "exercise_barbell_hip_thrust_name" -> R.string.exercise_barbell_hip_thrust_name
    "exercise_barbell_hip_thrust_description" -> R.string.exercise_barbell_hip_thrust_description
    "exercise_barbell_clean_name" -> R.string.exercise_barbell_clean_name
    "exercise_barbell_clean_description" -> R.string.exercise_barbell_clean_description
    "exercise_squat_name" -> R.string.exercise_squat_name
    "exercise_squat_description" -> R.string.exercise_squat_description
    "exercise_barbell_lunge_name" -> R.string.exercise_barbell_lunge_name
    "exercise_barbell_lunge_description" -> R.string.exercise_barbell_lunge_description
    "exercise_romanian_deadlift_name" -> R.string.exercise_romanian_deadlift_name
    "exercise_romanian_deadlift_description" -> R.string.exercise_romanian_deadlift_description
    "exercise_cable_leg_curl_name" -> R.string.exercise_cable_leg_curl_name
    "exercise_cable_leg_curl_description" -> R.string.exercise_cable_leg_curl_description
    "exercise_cable_pull_through_name" -> R.string.exercise_cable_pull_through_name
    "exercise_cable_pull_through_description" -> R.string.exercise_cable_pull_through_description
    "exercise_bodyweight_squat_name" -> R.string.exercise_bodyweight_squat_name
    "exercise_bodyweight_squat_description" -> R.string.exercise_bodyweight_squat_description
    "exercise_bodyweight_step_ups_name" -> R.string.exercise_bodyweight_step_ups_name
    "exercise_bodyweight_step_ups_description" -> R.string.exercise_bodyweight_step_ups_description
    "exercise_bodyweight_lunge_name" -> R.string.exercise_bodyweight_lunge_name
    "exercise_bodyweight_lunge_description" -> R.string.exercise_bodyweight_lunge_description
    "exercise_machine_leg_curl_name" -> R.string.exercise_machine_leg_curl_name
    "exercise_machine_leg_curl_description" -> R.string.exercise_machine_leg_curl_description
    "exercise_machine_leg_extension_name" -> R.string.exercise_machine_leg_extension_name
    "exercise_machine_leg_extension_description" -> R.string.exercise_machine_leg_extension_description
    "exercise_machine_hack_squat_name" -> R.string.exercise_machine_hack_squat_name
    "exercise_machine_hack_squat_description" -> R.string.exercise_machine_hack_squat_description
    "exercise_leg_press_name" -> R.string.exercise_leg_press_name
    "exercise_leg_press_description" -> R.string.exercise_leg_press_description
    "exercise_abduction_machine_name" -> R.string.exercise_abduction_machine_name
    "exercise_abduction_machine_description" -> R.string.exercise_abduction_machine_description
    "exercise_adduction_machine_name" -> R.string.exercise_adduction_machine_name
    "exercise_adduction_machine_description" -> R.string.exercise_adduction_machine_description
    "exercise_machine_glute_kickback_name" -> R.string.exercise_machine_glute_kickback_name
    "exercise_machine_glute_kickback_description" -> R.string.exercise_machine_glute_kickback_description
    "exercise_bulgarian_split_squat_name" -> R.string.exercise_bulgarian_split_squat_name
    "exercise_bulgarian_split_squat_description" -> R.string.exercise_bulgarian_split_squat_description
    "exercise_dumbbell_lunges_name" -> R.string.exercise_dumbbell_lunges_name
    "exercise_dumbbell_lunges_description" -> R.string.exercise_dumbbell_lunges_description
    "exercise_goblet_squat_name" -> R.string.exercise_goblet_squat_name
    "exercise_goblet_squat_description" -> R.string.exercise_goblet_squat_description
    "exercise_dumbbell_step_ups_name" -> R.string.exercise_dumbbell_step_ups_name
    "exercise_dumbbell_step_ups_description" -> R.string.exercise_dumbbell_step_ups_description
    "exercise_dumbbell_romanian_deadlift_name" -> R.string.exercise_dumbbell_romanian_deadlift_name
    "exercise_dumbbell_romanian_deadlift_description" -> R.string.exercise_dumbbell_romanian_deadlift_description
    "exercise_barbell_calf_raises_name" -> R.string.exercise_barbell_calf_raises_name
    "exercise_barbell_calf_raises_desc" -> R.string.exercise_barbell_calf_raises_desc
    "exercise_calf_raises_name" -> R.string.exercise_calf_raises_name
    "exercise_calf_raises_desc" -> R.string.exercise_calf_raises_desc
    "exercise_single_leg_calf_raises_name" -> R.string.exercise_single_leg_calf_raises_name
    "exercise_single_leg_calf_raises_desc" -> R.string.exercise_single_leg_calf_raises_desc
    "exercise_machine_calf_raises_name" -> R.string.exercise_machine_calf_raises_name
    "exercise_machine_calf_raises_desc" -> R.string.exercise_machine_calf_raises_desc
    "exercise_dumbbell_calf_raises_name" -> R.string.exercise_dumbbell_calf_raises_name
    "exercise_dumbbell_calf_raises_desc" -> R.string.exercise_dumbbell_calf_raises_desc
    "exercise_push_and_press_name" -> R.string.exercise_push_and_press_name
    "exercise_push_and_press_desc" -> R.string.exercise_push_and_press_desc
    "exercise_shoulder_press_name" -> R.string.exercise_shoulder_press_name
    "exercise_shoulder_press_desc" -> R.string.exercise_shoulder_press_desc
    "exercise_clean_and_press_name" -> R.string.exercise_clean_and_press_name
    "exercise_clean_and_press_desc" -> R.string.exercise_clean_and_press_desc
    "exercise_cable_side_raise_name" -> R.string.exercise_cable_side_raise_name
    "exercise_cable_side_raise_desc" -> R.string.exercise_cable_side_raise_desc
    "exercise_cable_rear_delt_fly_name" -> R.string.exercise_cable_rear_delt_fly_name
    "exercise_cable_rear_delt_fly_desc" -> R.string.exercise_cable_rear_delt_fly_desc
    "exercise_cable_face_pull_name" -> R.string.exercise_cable_face_pull_name
    "exercise_cable_face_pull_desc" -> R.string.exercise_cable_face_pull_desc
    "exercise_cable_shoulder_press_name" -> R.string.exercise_cable_shoulder_press_name
    "exercise_cable_shoulder_press_desc" -> R.string.exercise_cable_shoulder_press_desc
    "exercise_handstand_pushups_name" -> R.string.exercise_handstand_pushups_name
    "exercise_handstand_pushups_desc" -> R.string.exercise_handstand_pushups_desc
    "exercise_planche_name" -> R.string.exercise_planche_name
    "exercise_planche_desc" -> R.string.exercise_planche_desc
    "exercise_front_lever_name" -> R.string.exercise_front_lever_name
    "exercise_front_lever_desc" -> R.string.exercise_front_lever_desc
    "exercise_back_lever_name" -> R.string.exercise_back_lever_name
    "exercise_back_lever_desc" -> R.string.exercise_back_lever_desc
    "exercise_machine_shoulder_press_name" -> R.string.exercise_machine_shoulder_press_name
    "exercise_machine_shoulder_press_desc" -> R.string.exercise_machine_shoulder_press_desc
    "exercise_front_raise_name" -> R.string.exercise_front_raise_name
    "exercise_front_raise_desc" -> R.string.exercise_front_raise_desc
    "exercise_side_raise_name" -> R.string.exercise_side_raise_name
    "exercise_side_raise_desc" -> R.string.exercise_side_raise_desc
    "exercise_dumbbell_shoulder_press_name" -> R.string.exercise_dumbbell_shoulder_press_name
    "exercise_dumbbell_shoulder_press_desc" -> R.string.exercise_dumbbell_shoulder_press_desc
    "exercise_dumbbell_rear_delt_row_name" -> R.string.exercise_dumbbell_rear_delt_row_name
    "exercise_dumbbell_rear_delt_row_desc" -> R.string.exercise_dumbbell_rear_delt_row_desc
    else -> R.string.exercise_name_error
}

fun getVariations(keys: List<String>): List<Int> = keys.map {
    getVariation(it)
}

fun getVariation(key: String): Int = when (key) {
    "exercise_variation_pushup_wide" -> R.string.exercise_variation_pushup_wide
    "exercise_variation_pushup_incline" -> R.string.exercise_variation_pushup_incline
    "exercise_variation_pushup_decline" -> R.string.exercise_variation_pushup_decline
    "exercise_variation_pushup_single_arm" -> R.string.exercise_variation_pushup_single_arm
    "exercise_variation_dumbbell_incline" -> R.string.exercise_variation_dumbbell_incline
    "exercise_variation_dumbbell_decline" -> R.string.exercise_variation_dumbbell_decline
    "exercise_variation_dumbbell_single_arm" -> R.string.exercise_variation_dumbbell_single_arm
    "exercise_variation_dumbbell_fly_incline" -> R.string.exercise_variation_dumbbell_fly_incline
    "exercise_variation_dumbbell_fly_decline" -> R.string.exercise_variation_dumbbell_fly_decline
    "exercise_variation_preacher" -> R.string.exercise_variation_preacher
    "exercise_variation_scott" -> R.string.exercise_variation_scott
    "exercise_variation_bar" -> R.string.exercise_variation_bar
    "exercise_variation_rope" -> R.string.exercise_variation_rope
    "exercise_variation_handles" -> R.string.exercise_variation_handles
    "exercise_variation_alternating" -> R.string.exercise_variation_alternating
    "exercise_variation_inclined_bench" -> R.string.exercise_variation_dumbbell_inclined_bench
    "exercise_variation_pullup_single_arm" -> R.string.exercise_variation_pullup_single_arm
    "exercise_variation_chinup_close_grip" -> R.string.exercise_variation_chinup_close_grip
    "exercise_variation_lat_pulldown_vbar" -> R.string.exercise_variation_lat_pulldown_vbar
    "exercise_variation_squat_front" -> R.string.exercise_variation_squat_front
    "exercise_variation_squat_hack" -> R.string.exercise_variation_squat_hack
    "exercise_variation_bodyweight_squat_single_leg" -> R.string.exercise_variation_squat_bodyweight_single_leg
    "exercise_variation_arnold_press" -> R.string.exercise_variation_arnold_press
    "" -> R.string.empty_variation  // no variation
    "no_variation" -> R.string.no_variation
    else -> R.string.exercise_variation_error
}

fun getMuscleResource(muscleResKey: String): Int = when (muscleResKey) {
    "muscles_see_all" -> R.string.muscles_see_all
    "muscles_abs" -> R.string.muscles_abs
    "muscles_back" -> R.string.muscles_back
    "muscles_biceps" -> R.string.muscles_biceps
    "muscles_calves" -> R.string.muscles_calves
    "muscles_chest" -> R.string.muscles_chest
    "muscles_glutes" -> R.string.muscles_glutes
    "muscles_hamstrings" -> R.string.muscles_hamstrings
    "muscles_quadriceps" -> R.string.muscles_quadriceps
    "muscles_shoulders" -> R.string.muscles_shoulders
    "muscles_triceps" -> R.string.muscles_triceps
    else -> R.string.muscles_error
}
