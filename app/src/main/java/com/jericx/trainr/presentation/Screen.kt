package com.jericx.trainr.presentation

import com.jericx.trainr.domain.unstuck.intent.DirectReason
import com.jericx.trainr.presentation.purchases.PaywallReason

sealed class Screen(val route: String) {
    data object SplashScreen : Screen("splash_screen")
    data object Welcome : Screen("welcome_screen")
    data object BasicInfo : EditableStep("basic_info_screen")
    data object BodyMetrics : EditableStep("body_metrics_screen")
    data object FitnessGoal : EditableStep("fitness_goal_screen")
    data object WorkoutSetup : EditableStep("workout_setup_screen")
    data object Limitations : EditableStep("limitations_screen")
    data object Review : Screen("review_screen?fromPlan={fromPlan}&profileOnly={profileOnly}") {
        const val ARG_FROM_PLAN = "fromPlan"

        // Editing the profile without regenerating: the review saves and
        // returns instead of leading into generation.
        const val ARG_PROFILE_ONLY = "profileOnly"

        fun createRoute(fromPlan: Boolean = false, profileOnly: Boolean = false) =
            "review_screen?fromPlan=$fromPlan&profileOnly=$profileOnly"
    }
    data object Generating : Screen("generating_screen")
    data object GeneratingNextWeek : Screen("generating_next_week_screen")
    data object RegeneratingWeek : Screen("regenerating_week_screen")

    // An onboarding step that the review screen can reopen on its own: in
    // edit mode, finishing the step returns to the review instead of walking
    // the rest of the flow.
    sealed class EditableStep(val baseRoute: String) : Screen("$baseRoute?edit={edit}") {
        fun createRoute(edit: Boolean = false) = "$baseRoute?edit=$edit"

        companion object {
            const val ARG_EDIT = "edit"
        }
    }
    // The reason someone reached a paid action, carried through so the paywall
    // can lead with it rather than with every feature at once.
    data object Paywall : Screen("paywall_screen?reason={reason}") {
        const val ARG_REASON = "reason"

        fun createRoute(reason: PaywallReason) = "paywall_screen?reason=${reason.name}"
    }

    // Whether this shows the offer or the subscription depends on the
    // entitlement, which is not the screen's identity.
    data object Pro : Screen("pro_screen")

    data object Home : Screen("home_screen")

    // One stored week, opened from Weekly Progress. Home always shows the
    // newest week, so this is the only way back into an earlier one.
    data object WeekPlan : Screen("week_plan_screen/{weekNumber}") {
        const val ARG_WEEK_NUMBER = "weekNumber"

        fun createRoute(weekNumber: Int) = "week_plan_screen/$weekNumber"
    }
    data object WeeklyProgress : Screen("weekly_progress_screen")
    data object RoutineDetail : Screen("routine_detail_screen/{dayNumber}?weekNumber={weekNumber}") {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_WEEK_NUMBER = "weekNumber"

        // Days opened from home carry no week: they belong to the newest one.
        const val LATEST_WEEK = -1

        fun createRoute(dayNumber: Int, weekNumber: Int = LATEST_WEEK) =
            "routine_detail_screen/$dayNumber?weekNumber=$weekNumber"
    }
    // A nested graph so the draft lives exactly as long as the flow does: the
    // shared view model is scoped to this entry and dies when the graph pops.
    data object Adjust : Screen(
        "adjust_graph/{dayNumber}?weekNumber={weekNumber}&reason={reason}" +
            "&exerciseId={exerciseId}&minutes={minutes}"
    ) {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_WEEK_NUMBER = "weekNumber"
        const val ARG_REASON = "reason"
        const val ARG_EXERCISE_ID = "exerciseId"

        // A limit already confirmed for this weekday, carried from home so the
        // flow opens on the answer instead of asking for it again.
        const val ARG_MINUTES = "minutes"

        const val NO_EXERCISE = -1L
        const val NO_MINUTES = -1

        fun createRoute(
            dayNumber: Int,
            weekNumber: Int,
            reason: DirectReason,
            exerciseId: Long? = null,
            minutes: Int = NO_MINUTES
        ) = "adjust_graph/$dayNumber?weekNumber=$weekNumber&reason=${reason.name}" +
            "&exerciseId=${exerciseId ?: NO_EXERCISE}&minutes=$minutes"
    }
    // The graph carries the arguments, so its first screen is picked from the
    // reason rather than from four graphs that differ only in where they open.
    data object AdjustEntry : Screen("adjust_entry")
    data object AdjustTime : Screen("adjust_time")
    data object AdjustEquipment : Screen("adjust_equipment")
    data object AdjustReview : Screen("adjust_review")
    data object AdjustContext : Screen("adjust_context")
    data object AdjustPain : Screen("adjust_pain")

    // The week travels with the day: the follow-up has to find the session
    // that was just saved, which need not be in the newest week.
    data object DayCompleted : Screen("day_completed_screen/{dayNumber}?weekNumber={weekNumber}") {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_WEEK_NUMBER = "weekNumber"

        fun createRoute(dayNumber: Int, weekNumber: Int) =
            "day_completed_screen/$dayNumber?weekNumber=$weekNumber"
    }
    data object SessionSaved : Screen(
        "session_saved_screen/{dayNumber}?performed={performed}&planned={planned}" +
            "&weekNumber={weekNumber}"
    ) {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_PERFORMED = "performed"
        const val ARG_PLANNED = "planned"
        const val ARG_WEEK_NUMBER = "weekNumber"

        fun createRoute(dayNumber: Int, performed: Int, planned: Int, weekNumber: Int) =
            "session_saved_screen/$dayNumber?performed=$performed&planned=$planned" +
                "&weekNumber=$weekNumber"
    }
    // The week is what is celebrated; the day is carried so the follow-up can
    // ask about the session that has just been saved.
    data object WeekCompleted : Screen("week_completed_screen/{weekNumber}?dayNumber={dayNumber}") {
        const val ARG_WEEK_NUMBER = "weekNumber"
        const val ARG_DAY_NUMBER = "dayNumber"

        const val NO_DAY = -1

        fun createRoute(weekNumber: Int, dayNumber: Int = NO_DAY) =
            "week_completed_screen/$weekNumber?dayNumber=$dayNumber"
    }

    // The question and its follow-up write against one adjustment, so the graph
    // owns the id and every step reads the same view model scoped to it.
    data object Feedback : Screen("feedback_graph/{adjustmentId}") {
        const val ARG_ADJUSTMENT_ID = "adjustmentId"

        fun createRoute(adjustmentId: Long) = "feedback_graph/$adjustmentId"
    }
    data object AdjustmentFeedback : Screen("adjustment_feedback")
    data object FeedbackDetail : Screen("feedback_detail")
    data object FeedbackOutcome : Screen("feedback_outcome")
    data object FeedbackPain : Screen("feedback_pain")

    // The week travels with the day for the same reason the completion screens
    // carry it: a note belongs to the session it was written about.
    data object Debrief : Screen("debrief/{dayNumber}?weekNumber={weekNumber}") {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_WEEK_NUMBER = "weekNumber"

        fun createRoute(dayNumber: Int, weekNumber: Int = RoutineDetail.LATEST_WEEK) =
            "debrief/$dayNumber?weekNumber=$weekNumber"
    }
    data object NoteSaved : Screen("note_saved/{dayId}") {
        const val ARG_DAY_ID = "dayId"

        fun createRoute(dayId: Long) = "note_saved/$dayId"
    }
    data object Preferences : Screen("training_preferences")
    data object EditPreference : Screen("edit_preference/{id}") {
        const val ARG_ID = "id"

        fun createRoute(id: Long) = "edit_preference/$id"
    }

    // A nested graph for the same reason Adjust is one: the draft lives in a
    // view model scoped to this entry, so it is there for the picker and the
    // exercise page and gone the moment the edit is saved or thrown away.
    // The week is not carried: only the newest one can be edited, and an older
    // one is a record.
    data object EditWorkout : Screen("edit_workout_graph/{dayNumber}?dayId={dayId}") {
        const val ARG_DAY_NUMBER = "dayNumber"
        const val ARG_DAY_ID = "dayId"

        // A workout being built has no row yet; the slot says where it goes.
        const val NEW_DAY = 0L

        fun createRoute(dayNumber: Int, dayId: Long = NEW_DAY) =
            "edit_workout_graph/$dayNumber?dayId=$dayId"
    }
    data object WorkoutEditor : Screen("workout_editor")
    data object ExercisePicker : Screen("exercise_picker?replacing={replacing}") {
        const val ARG_REPLACING = "replacing"

        // Adding, not replacing: no exercise in the draft is being swapped.
        const val NOTHING = -1

        fun createRoute(replacing: Int = NOTHING) = "exercise_picker?replacing=$replacing"
    }
    data object ExerciseDetail : Screen("exercise_detail/{exerciseKey}?replacing={replacing}&offer={offer}") {
        const val ARG_EXERCISE_KEY = "exerciseKey"
        const val ARG_REPLACING = "replacing"

        // Whether the page may put the movement into the workout. Opened on a
        // movement already in it, there is nothing to offer.
        const val ARG_OFFER = "offer"

        fun createRoute(
            exerciseKey: String,
            replacing: Int = ExercisePicker.NOTHING,
            offer: Boolean = false
        ) = "exercise_detail/$exerciseKey?replacing=$replacing&offer=$offer"
    }
    // A movement of today's workout, opened from its name: the page the editor
    // shows, there only to read. The argument shares the editor's name so the
    // same view model reads it.
    data object WorkoutExercise : Screen("workout_exercise/{exerciseKey}") {
        fun createRoute(exerciseKey: String) = "workout_exercise/$exerciseKey"
    }
    data object OwnExercise : Screen("own_exercise?name={name}&replacing={replacing}&editing={editing}") {
        const val ARG_NAME = "name"
        const val ARG_REPLACING = "replacing"

        // The key of one of theirs to change, rather than a new one to make.
        const val ARG_EDITING = "editing"

        // What the picker hands back to itself once a movement has been made.
        const val RESULT_CREATED = "createdExercise"

        // Set when one of theirs was deleted from its page, so the list the
        // page was opened from stops offering it.
        const val RESULT_DELETED = "deletedExercise"

        // Set when one of theirs was changed, so the pages under the form show
        // it as it now is.
        const val RESULT_EDITED = "editedExercise"

        // What was typed in the search is most often the name they wanted.
        fun createRoute(
            name: String = "",
            replacing: Int = ExercisePicker.NOTHING,
            editing: String = ""
        ) = "own_exercise?name=${android.net.Uri.encode(name)}&replacing=$replacing" +
            "&editing=${android.net.Uri.encode(editing)}"
    }
}
