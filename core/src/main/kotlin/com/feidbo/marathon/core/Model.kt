package com.feidbo.marathon.core

import java.time.LocalDate

/** The type of run planned for a day. Drives the pace target and the feedback rules. */
enum class RunKind(val title: String, val isKey: Boolean = false) {
    NONE("No run"),
    REST("Rest day"),
    EASY("Easy run"),
    EASY_STRIDES("Easy run + strides"),
    RECOVERY("Recovery run"),
    SHAKEOUT("Shakeout run"),
    LONG("Long run"),
    FARTLEK("Fartlek", isKey = true),
    HILLS("Hill repeats", isKey = true),
    TEMPO("Tempo run", isKey = true),
    MARATHON_PACE("Marathon-pace run", isKey = true),
    HALF_RACE("Half marathon", isKey = true),
    RACE("Eugene Marathon", isKey = true);

    val isRun: Boolean get() = this != NONE && this != REST
    val isEasyType: Boolean get() = this in setOf(EASY, EASY_STRIDES, RECOVERY, SHAKEOUT, LONG)
}

/** Which strength prescription applies to a day. */
enum class StrengthKind(val title: String) {
    NONE(""),
    LEARN("Strength · learn the movements"),
    PHASE1("Strength · build"),
    PHASE2("Strength · heavy"),
    PHASE3("Strength · heavy, once a week"),
    LIGHT("Strength · light"),
    /** The second ab session of the week in Phase 3 and the light weeks (your request, Nov 28 2026). */
    ABS("Abs + posture · second session this week");

    val isPlanned: Boolean get() = this != NONE
    /** A full strength session (not the abs-only day): counts toward lift totals and badges. */
    val isLift: Boolean get() = isPlanned && this != ABS
    /** Short name for lists: "strength" or "abs". */
    val short: String get() = if (this == ABS) "abs" else "strength"
}

enum class Phase(val number: Int, val title: String, val focus: String) {
    REBUILD(1, "Rebuild", "Easy running, strides, building strength"),
    BASE(2, "Strength & base", "Heavier lifting, hills, tempo"),
    SPECIFIC(3, "Marathon-specific", "Marathon pace, long runs to 20 mi"),
    TAPER(4, "Taper & race", "Less volume, same intensity"),
}

/** One day of the plan exactly as written in the plan document. */
data class PlannedDay(
    val index: Int,            // 0-based position in the plan
    val date: LocalDate,
    val week: Int,             // plan week, 0..27
    val label: String,         // "Day 4" or "Race"
    val text: String,          // workout text from the plan, without the stretch note
    val miles: Double,
    val run: RunKind,
    val strength: StrengthKind,
    val mpMiles: Double = 0.0, // miles at marathon pace within the run
    val weekNote: String = "",
) {
    val phase: Phase get() = phaseFor(date)
    val isTrainingDay: Boolean get() = run.isRun || strength.isPlanned
}

fun phaseFor(date: LocalDate): Phase = when {
    date < LocalDate.of(2026, 12, 14) -> Phase.REBUILD
    date < LocalDate.of(2027, 2, 8) -> Phase.BASE
    date < LocalDate.of(2027, 4, 5) -> Phase.SPECIFIC
    else -> Phase.TAPER
}

enum class DayStatus { DONE, PARTIAL, MISSED }

enum class MissReason(val label: String) {
    SICK_MILD("Sick: head cold only (above the neck)"),
    SICK_SYSTEMIC("Sick: fever, chest or body aches"),
    PAIN("Pain or injury"),
    TIRED("Worn out / overly tired"),
    BUSY("No time / life got in the way"),
    OTHER("Something else"),
}

/** How a strength exercise felt compared with the target effort. */
enum class Feel(val label: String) {
    EASY("Easy"),
    RIGHT("Just right"),
    HARD("Too hard"),
}

data class RunLog(
    val distance: Double,
    val paceSec: Int? = null,         // average pace, seconds per mile
    val segmentPaceSec: Int? = null,  // pace of the tempo / marathon-pace portion
    val effort: Int? = null,          // 1–10
    val pain: Boolean = false,
    val raceTimeSec: Int? = null,     // finish time on race days
    val avgHr: Int? = null,           // average heart rate from the watch
)

data class SetLog(val weight: Double, val reps: Int)

data class ExerciseLog(
    val exerciseId: String,
    val sets: List<SetLog>,
    val feel: Feel? = null,      // older logs; newer ones record reps in reserve instead
    val rir: Int? = null,        // reps left in the tank on the last set
    val perSide: Boolean = false, // logged as a one-leg-at-a-time exercise (reps and weight are per leg)
    val bodyweight: Boolean = false, // the no-equipment version was done
) {
    val topWeight: Double get() = sets.maxOfOrNull { it.weight } ?: 0.0
}

data class DayLog(
    val dayIndex: Int,
    val status: DayStatus,
    val run: RunLog? = null,
    val strength: List<ExerciseLog> = emptyList(),
    val missReason: MissReason? = null,
    val xp: Int = 0,
    val plannedMiles: Double? = null,   // the distance the schedule asked for when this was logged
)

data class Settings(
    val marathonPaceSec: Int = 618,      // 10:18 per mile, for a 4:30 finish
    val preplanLongestMiles: Double = 3.5,
    val halfTimeSec: Int? = null,
    /** Personal easy-run heart-rate cap, calibrated with the talk test (docs/decisions.md §5). */
    val easyHrCap: Int? = null,
    /** The yoga video that replaces the stretch routine (user's choice, Nov 2026). */
    val yogaUrl: String = DEFAULT_YOGA_URL,
    /** Days of the month you can't train (docs/decisions.md, Dec 10 2026). */
    val blockedDays: Set<BlockedDay> = Availability.DEFAULT,
    /** Plan days that match a blocked rule but that you're free on after all ("Swap back"). */
    val freeDays: Set<Int> = emptySet(),
    /** Lean-out goal weight in lb (Dec 19 2026); null until you set one. The deficit stops there (LeanOut). */
    val leanGoalLb: Double? = null,
)

const val DEFAULT_YOGA_URL = "https://m.youtube.com/watch?v=VT5PpAzb1DA"
