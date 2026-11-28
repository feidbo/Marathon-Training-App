package com.feidbo.marathon.core

/** Whether a logged day counts as fully done or partly done. */
fun completionStatus(day: PlannedDay, run: RunLog?, strength: List<ExerciseLog>): DayStatus {
    if (!day.isTrainingDay) return DayStatus.DONE
    val required = when (day.run) {
        RunKind.HALF_RACE -> 13.1                // the plan's 15.5 includes warm-up and cool-down
        RunKind.RACE -> 26.0                     // GPS often reads a little short or long
        else -> day.miles * 0.9
    }
    val ranEnough = !day.run.isRun || (run != null && run.distance >= required - 0.01)
    // The routine is 5 exercises plus the optional pull-up, or 3 while the calf guidance holds back the calf raises.
    // The abs-only day has 2 exercises.
    val lifted = !day.strength.isPlanned ||
        strength.count { e -> e.sets.any { it.reps > 0 } } >= if (day.strength == StrengthKind.ABS) 2 else 3
    return if (ranEnough && lifted) DayStatus.DONE else DayStatus.PARTIAL
}

data class ExerciseHistoryEntry(val dayIndex: Int, val strength: StrengthKind, val log: ExerciseLog)

/** Every logged set of an exercise, oldest first. */
fun exerciseHistory(exerciseId: String, logs: Map<Int, DayLog>): List<ExerciseHistoryEntry> =
    logs.values.sortedBy { it.dayIndex }.mapNotNull { dl ->
        val e = dl.strength.firstOrNull { it.exerciseId == exerciseId && it.sets.any { s -> s.reps > 0 } }
            ?: return@mapNotNull null
        ExerciseHistoryEntry(dl.dayIndex, Plan.days.getOrNull(dl.dayIndex)?.strength ?: StrengthKind.NONE, e)
    }

/**
 * The benchmark for an exercise: the most recent working (non-light) session before [beforeIndex].
 * Light and learning sessions are skipped so they don't drag the benchmark down.
 */
fun lastWorkingSet(exerciseId: String, beforeIndex: Int, logs: Map<Int, DayLog>): ExerciseHistoryEntry? {
    val history = exerciseHistory(exerciseId, logs).filter { it.dayIndex < beforeIndex }
    return history.lastOrNull { it.strength != StrengthKind.LIGHT && it.strength != StrengthKind.LEARN }
        ?: history.lastOrNull()
}
