package com.feidbo.marathon.core

import kotlin.math.roundToInt

/**
 * Injury mode (docs/decisions.md, Dec 14 2026 amendment; evidence in docs/evidence/injury.md).
 *
 * Running stops, run days become cross-training, and a daily check-in counts pain-free days. After
 * [InjuryMode.PAIN_FREE_DAYS] pain-free days in a row with no tender spot on the bone, a walk-run ladder brings
 * running back on alternate days, distance before speed. Any pain steps you back a level. When the ladder is done
 * you rejoin the plan; the long-run rule then rebuilds your distance and hard sessions stay easy until it has.
 *
 * Sources: Warden 2021 (JOSPT; abstract) for "pain-free during daily activities for 5 consecutive days" and
 * "volume before speed"; George 2024 (Sports Med scoping review) for the walk-run pattern (two 30–60 s runs with
 * ~60 s walks to start, +1–2 min a step, alternate days, repeat each level, rest and drop a level on pain); Kahanov
 * 2015 for cross-training (cycling, pool running, swimming) and resolved point tenderness. The exact ladder steps
 * are the app's choice inside those published ranges. A clinician's timeline always comes first.
 */

/** A daily foot check-in. */
data class FootCheck(
    val dayIndex: Int,
    /** Pain during everyday activities (walking around) today, 0–10. */
    val pain: Int,
    /** A spot on the bone that hurts when you press it. */
    val tender: Boolean = false,
    val note: String = "",
) {
    val painFree: Boolean get() = pain == 0 && !tender
}

/** One walk-run session of the return-to-run ladder. */
data class WalkRunLog(
    val dayIndex: Int,
    val level: Int,
    /** No pain during or right after. (The next day's check-in counts too.) */
    val painFree: Boolean,
    val miles: Double? = null,
)

data class Injury(
    /** Plan day injury mode started. */
    val startDay: Int,
    val area: String = "",
    val checks: List<FootCheck> = emptyList(),
    val sessions: List<WalkRunLog> = emptyList(),
    /** Days you cross-trained. */
    val crossDays: Set<Int> = emptySet(),
    /** Day the return-to-run ladder started; null while you're still resting. */
    val ladderDay: Int? = null,
    /** A doctor or physical therapist has examined the foot and OK'd running. */
    val cleared: Boolean = false,
    /** First day back on the plan; null while injury mode is on. */
    val endDay: Int? = null,
) {
    val active: Boolean get() = endDay == null
    fun covers(dayIndex: Int): Boolean = dayIndex >= startDay && (endDay == null || dayIndex < endDay)
    fun checkOn(dayIndex: Int): FootCheck? = checks.lastOrNull { it.dayIndex == dayIndex }
    fun sessionOn(dayIndex: Int): WalkRunLog? = sessions.lastOrNull { it.dayIndex == dayIndex }
    /** Ever reported a tender spot on the bone (a sign of a possible bone stress injury). */
    val everTender: Boolean get() = checks.any { it.tender }
}

/** One step of the return-to-run ladder. Level 0 is the walking test. */
data class LadderLevel(val number: Int, val runMin: Int, val reps: Int) {
    val isWalk: Boolean get() = number == 0
    /** Pain-free sessions needed before moving up ("repeat each level several times" — George 2024). */
    val repeats: Int get() = if (isWalk) 1 else 2
    val runMinutes: Int get() = runMin * reps
    /** With a 5-minute walk before and after, and 1-minute walks between runs. */
    val totalMinutes: Int get() = if (isWalk) WALK_TEST_MIN else 5 + runMinutes + (reps - 1) + 5
    val short: String
        get() = when {
            isWalk -> "Brisk walk, $WALK_TEST_MIN min"
            reps == 1 -> "Run $runMin min without stopping"
            else -> "$reps × $runMin min run, 1 min walk between"
        }
    val detail: String
        get() = when {
            isWalk -> "Walk briskly for $WALK_TEST_MIN minutes. Every study in the review agreed walking must be pain-free before running."
            else -> "Walk 5 min to warm up. $short. Walk 5 min to cool down. Easy, slower than your usual easy pace, " +
                "on flat ground. About $totalMinutes min in all."
        }

    companion object {
        const val WALK_TEST_MIN = 30
    }
}

enum class InjuryPhase { REST, LADDER, READY }

/** What injury mode says to do on one day. */
data class InjuryAdvice(val kind: Kind, val title: String, val detail: String, val level: LadderLevel? = null) {
    enum class Kind { CHECK_IN, CROSS_TRAIN, REST, WALK_RUN, SESSION_DONE, OFF_DAY, PAIN_REST, BLOCKED, READY }
}

data class LadderState(
    /** Index into [InjuryMode.ladder] of the next session. */
    val level: Int,
    /** Pain-free sessions done at that level since arriving there. */
    val doneAtLevel: Int,
    /** The last session hurt and no pain-free check-in has come since. */
    val needsRest: Boolean,
    val lastSessionDay: Int?,
    val stepBacks: Int,
) {
    val complete: Boolean get() = level >= InjuryMode.ladder.size
}

object InjuryMode {
    /** "Pain free during daily activities for 5 consecutive days" (Warden 2021). */
    const val PAIN_FREE_DAYS = 5
    /** A rough mid-easy pace, 12:22 /mi, to turn planned miles into cross-training minutes. */
    private val EASY_MID_SEC = (Paces.EASY_FAST + Paces.EASY_SLOW) / 2
    /** Text that starts every run day replaced by injury mode (the UI keys its title off it). */
    const val CROSS_PREFIX = "Injury mode:"

    /**
     * Starts with two 1-minute runs and 1-minute walks, then the runs grow by 1–2 minutes a step (George 2024),
     * ending with 30 minutes without stopping. Each level twice, on alternate days.
     */
    val ladder: List<LadderLevel> = listOf(
        LadderLevel(0, 0, 0),
        LadderLevel(1, 1, 2),
        LadderLevel(2, 1, 4),
        LadderLevel(3, 2, 4),
        LadderLevel(4, 3, 4),
        LadderLevel(5, 5, 3),
        LadderLevel(6, 7, 3),
        LadderLevel(7, 9, 3),
        LadderLevel(8, 30, 1),
    )

    fun phase(inj: Injury): InjuryPhase = when {
        inj.ladderDay == null -> InjuryPhase.REST
        ladderState(inj).complete -> InjuryPhase.READY
        else -> InjuryPhase.LADDER
    }

    /** Cross-training minutes matching a planned run: the time it would take at an easy pace, to the nearest 5. */
    fun crossMinutes(miles: Double): Int = (((miles * EASY_MID_SEC / 60.0) / 5.0).roundToInt() * 5).coerceAtLeast(20)

    /** Miles a walk-run covered: what you entered, or its running minutes at an easy pace. */
    fun sessionMiles(s: WalkRunLog): Double {
        s.miles?.let { return it }
        val level = ladder.getOrNull(s.level) ?: return 0.0
        return if (level.isWalk) 0.0 else quarter(level.runMinutes * 60.0 / EASY_MID_SEC)
    }

    /** Pain-free check-ins in a row, ending on [dayIndex] (or the day before, if today's isn't in yet). */
    fun painFreeStreak(inj: Injury, dayIndex: Int): Int {
        var d = if (inj.checkOn(dayIndex) == null) dayIndex - 1 else dayIndex
        var n = 0
        while (d >= inj.startDay) {
            val c = inj.checkOn(d) ?: break
            if (!c.painFree) break
            n++; d--
        }
        return n
    }

    /** Enough pain-free days in a row, that day's own check-in included: running never starts before today's pain is known. */
    fun canStartLadder(inj: Injury, dayIndex: Int): Boolean =
        inj.ladderDay == null && inj.checkOn(dayIndex) != null && painFreeStreak(inj, dayIndex) >= PAIN_FREE_DAYS && (!inj.everTender || inj.cleared)

    /** A session hurt if you said so, or if the next day's check-in had any pain or a tender spot. */
    fun hurt(inj: Injury, s: WalkRunLog): Boolean =
        !s.painFree || inj.checkOn(s.dayIndex + 1)?.painFree == false

    /**
     * Replays the sessions: [LadderLevel.repeats] pain-free sessions move you up a level; a session that hurt
     * drops you one level ("rest until symptoms have resolved, then resume at a lower level" — George 2024).
     */
    fun ladderState(inj: Injury): LadderState {
        var level = 0
        var done = 0
        var steps = 0
        var hurtDay: Int? = null
        val sessions = inj.sessions.filter { s -> inj.ladderDay?.let { s.dayIndex >= it } ?: false }.sortedBy { it.dayIndex }
        for (s in sessions) {
            if (hurt(inj, s)) {
                level = maxOf(0, minOf(level, s.level) - 1)
                done = 0
                steps++
                hurtDay = if (!s.painFree) s.dayIndex else s.dayIndex + 1
            } else {
                hurtDay = null
                val at = ladder.getOrNull(level) ?: break
                done++
                if (done >= at.repeats) { level++; done = 0 }
            }
        }
        val needsRest = hurtDay?.let { h -> inj.checks.none { it.dayIndex > h && it.painFree } } ?: false
        return LadderState(level, done, needsRest, sessions.lastOrNull()?.dayIndex, steps)
    }

    /**
     * Advice for plan day [day] (as written, before injury mode changed it). [blocked]: a day you can't train.
     */
    fun advice(inj: Injury, day: PlannedDay, blocked: Boolean = false): InjuryAdvice {
        val i = day.index
        val check = inj.checkOn(i)
        val cross = crossMinutes(day.miles)
        fun crossOrRest(prefix: String = ""): InjuryAdvice = if (day.run.isRun) InjuryAdvice(
            InjuryAdvice.Kind.CROSS_TRAIN, "${prefix}Cross-train ~$cross min",
            "Instead of today's ${formatMiles(day.miles)} mi: cycling, pool running or swimming, easy to moderate. " +
                "Only if it's pain-free during, after and the next day; stop if the foot hurts.",
        ) else InjuryAdvice(InjuryAdvice.Kind.REST, "${prefix}Rest day", "A rest day on the plan too. Walking around is fine if it doesn't hurt.")

        if (blocked) return InjuryAdvice(InjuryAdvice.Kind.BLOCKED, "No training today", "A day you can't train.")
        return when (phase(inj)) {
            InjuryPhase.REST -> when {
                check == null -> InjuryAdvice(InjuryAdvice.Kind.CHECK_IN, "Check in first", "How does the foot feel walking around today?")
                else -> crossOrRest()
            }
            InjuryPhase.READY -> InjuryAdvice(
                InjuryAdvice.Kind.READY, "Ladder done — back to the plan",
                "You ran 30 minutes without pain twice. Rejoin the plan: the long-run rule rebuilds your distance, and " +
                    "hills, tempo and marathon-pace runs stay easy until your longest run is back to where it was.",
            )
            InjuryPhase.LADDER -> {
                val st = ladderState(inj)
                val level = ladder[st.level]
                val today = inj.sessionOn(i)
                when {
                    today != null -> InjuryAdvice(
                        InjuryAdvice.Kind.SESSION_DONE,
                        if (today.painFree) "Walk-run done ✓" else "Walk-run logged — it hurt",
                        if (today.painFree) "Check in tomorrow morning: any pain then counts too." else
                            "Rest from running until the foot is pain-free, then drop back a level.",
                        ladder.getOrNull(today.level),
                    )
                    check == null -> InjuryAdvice(InjuryAdvice.Kind.CHECK_IN, "Check in first", "Today's walk-run depends on how the foot feels.")
                    st.needsRest || !check.painFree -> crossOrRest("No running today · ").copy(
                        kind = if (day.run.isRun) InjuryAdvice.Kind.CROSS_TRAIN else InjuryAdvice.Kind.PAIN_REST,
                        detail = "The foot isn't pain-free yet. Rest from running until a check-in is 0/10 with no tender spot, " +
                            "then the ladder drops back a level." + if (day.run.isRun) " Cross-train only if it doesn't hurt." else "",
                    )
                    st.lastSessionDay == i - 1 -> crossOrRest("Off day · ").copy(
                        kind = if (day.run.isRun) InjuryAdvice.Kind.CROSS_TRAIN else InjuryAdvice.Kind.OFF_DAY,
                        detail = "Walk-runs go on alternate days so the bone recovers between them." +
                            if (day.run.isRun) " Cross-train ~$cross min if it's pain-free, or rest." else "",
                    )
                    else -> InjuryAdvice(InjuryAdvice.Kind.WALK_RUN, if (level.isWalk) "Walking test" else "Walk-run · level ${level.number} of ${ladder.size - 1}",
                        level.detail + " Stop and walk home if anything hurts.", level)
                }
            }
        }
    }

    /**
     * Strength while injured: no standing calf raises and no hops, the moves that load the front of the foot most.
     * Everything else stays, only if it's pain-free.
     */
    fun sessionOptions(calf: CalfStatus, injured: Boolean, date: java.time.LocalDate? = null) = SessionOptions(
        skipCalfRaises = injured || CalfGuide.skipRoutineCalfRaises(calf),
        plyometrics = !injured && CalfGuide.plyometricsAllowed(calf) && date != null && date < POGO_AND_POSTURE_DROPPED_FROM,
        absSets = date?.let(::abSetsOn) ?: ABS_SETS,
        posture = date != null && date < POGO_AND_POSTURE_DROPPED_FROM,
    )

    /** Plain-text summary of one check-in, for lists and the progress report. */
    fun describe(c: FootCheck): String = "pain ${c.pain}/10" + (if (c.tender) ", tender spot" else "") +
        (if (c.note.isNotBlank()) " — ${c.note.trim()}" else "")
}
