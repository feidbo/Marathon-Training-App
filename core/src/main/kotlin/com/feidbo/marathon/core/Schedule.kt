package com.feidbo.marathon.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor
import kotlin.math.roundToInt

enum class AdjustmentKind {
    LONG_RUN_CAP, REPEAT_WEEK, DROP_BACK, LIGHTER_WEEK,
    /** Running paused: injury mode (Injury.kt). */
    INJURY,
    /** A hard session run easy while distance rebuilds after an injury (distance before speed). */
    REBUILD,
}

data class Adjustment(val kind: AdjustmentKind, val message: String)

/** A plan day after any changes the app made because of what was actually logged. */
data class ScheduledDay(
    val original: PlannedDay,
    val day: PlannedDay,
    val adjustments: List<Adjustment> = emptyList(),
) {
    val index: Int get() = day.index
    val date: LocalDate get() = day.date
    val isAdjusted: Boolean get() = adjustments.isNotEmpty()
}

object Plan {
    val days: List<PlannedDay> by lazy { withAbsDays(planDays) }
    val start: LocalDate = LocalDate.of(2026, 10, 16)
    val raceDay: LocalDate = LocalDate.of(2027, 4, 25)

    /** Weeks the app never restructures: the half-marathon checkpoint and the taper. */
    val protectedWeeks = setOf(20, 25, 26, 27)
    /** Weeks the plan already makes lighter. */
    val lighterWeeks = setOf(4, 8, 12, 16, 20)

    /**
     * Abs twice a week throughout (your request, Nov 28 2026): in weeks with only one strength session (Phase 3 and
     * the light weeks), add an abs-only session on an easy day at least 3 days from it and followed by a rest day.
     */
    internal fun withAbsDays(days: List<PlannedDay>): List<PlannedDay> {
        val absDays = days.groupBy { it.week }.values.mapNotNull { week ->
            val lifts = week.filter { it.strength.isPlanned }
            val one = lifts.singleOrNull()?.takeIf { it.strength == StrengthKind.PHASE3 || it.strength == StrengthKind.LIGHT }
                ?: return@mapNotNull null
            week.firstOrNull { d ->
                d.run in setOf(RunKind.EASY, RunKind.EASY_STRIDES, RunKind.RECOVERY) && !d.strength.isPlanned &&
                    kotlin.math.abs(d.index - one.index) >= 3 && days.getOrNull(d.index + 1)?.run == RunKind.REST
            }?.index
        }.toSet()
        return days.map { if (it.index in absDays) it.copy(strength = StrengthKind.ABS) else it }
    }

    fun indexOf(date: LocalDate): Int = ChronoUnit.DAYS.between(start, date).toInt()
    fun dayOn(date: LocalDate): PlannedDay? = days.getOrNull(indexOf(date))
    fun weekDays(week: Int): List<PlannedDay> = days.filter { it.week == week }

    /**
     * The plan with strength sessions moved to the next day ([moves]: from-day index → to-day index), as asked
     * for when a strength day slips. A move only applies when the target day has no strength of its own.
     */
    fun withStrengthMoves(moves: Map<Int, Int>, swaps: Set<Int> = emptySet()): List<PlannedDay> {
        if (moves.isEmpty() && swaps.isEmpty()) return days
        val out = days.toMutableList()
        // Whole-day swaps first: day i's workout and the rest day after it trade places (dates stay put).
        for (i in swaps.sorted()) {
            val a = out.getOrNull(i) ?: continue
            val b = out.getOrNull(i + 1) ?: continue
            if (!a.isTrainingDay || b.isTrainingDay) continue
            out[i] = a.copy(text = b.text, miles = b.miles, run = b.run, strength = b.strength, mpMiles = b.mpMiles)
            out[i + 1] = b.copy(text = a.text, miles = a.miles, run = a.run, strength = a.strength, mpMiles = a.mpMiles)
        }
        for ((from, to) in moves) {
            val a = out.getOrNull(from) ?: continue
            val b = out.getOrNull(to) ?: continue
            if (!a.strength.isPlanned || b.strength.isPlanned) continue
            out[to] = b.copy(strength = a.strength)
            out[from] = a.copy(strength = StrengthKind.NONE)
        }
        return out
    }

    /**
     * Whether day [from]'s whole workout can swap with the next day: that day is a rest day, nothing's moved yet,
     * and (with [settings]) the next day isn't one you can't train.
     */
    fun canSwapDay(from: Int, swaps: Set<Int>, moves: Map<Int, Int>, settings: Settings? = null): Boolean {
        if (from in swaps || from - 1 in swaps || from + 1 in swaps) return false
        if (from in moves || moves.values.any { it == from || it == from + 1 }) return false
        val plan = withStrengthMoves(moves, swaps)
        val a = plan.getOrNull(from) ?: return false
        val b = plan.getOrNull(from + 1) ?: return false
        if (settings != null && Availability.isBlocked(b, settings)) return false
        return a.isTrainingDay && !b.isTrainingDay
    }

    /** Whether [from]'s strength can move to the next day: it has strength, tomorrow doesn't, and you can train then. */
    fun canMoveStrength(from: Int, moves: Map<Int, Int>, swaps: Set<Int> = emptySet(), settings: Settings? = null): Boolean {
        val plan = withStrengthMoves(moves, swaps)
        val a = plan.getOrNull(from) ?: return false
        val b = plan.getOrNull(from + 1) ?: return false
        if (settings != null && Availability.isBlocked(b, settings)) return false
        return a.strength.isPlanned && !b.strength.isPlanned && from !in moves
    }

    /**
     * Days you can't train that have a workout: each trades places with the rest day after it (Availability).
     * Days already swapped by hand, or next to one, are left alone; so is a blocked day not followed by a free rest day.
     */
    fun blockedSwaps(settings: Settings, swaps: Set<Int>, moves: Map<Int, Int>): Set<Int> {
        val base = withStrengthMoves(moves, swaps)
        val out = mutableSetOf<Int>()
        for (d in base) {
            if (!d.isTrainingDay || !Availability.isBlocked(d, settings)) continue
            if (d.index in swaps || d.index - 1 in swaps || d.index + 1 in swaps || d.index - 1 in out) continue
            val next = base.getOrNull(d.index + 1) ?: continue
            if (next.isTrainingDay || Availability.isBlocked(next, settings)) continue
            out += d.index
        }
        return out
    }

    /**
     * Changing the days you can't train only changes the plan from today on. Automatic swaps already behind you
     * become fixed swaps, and past days the new rules would block are marked free, so a past day never turns into a
     * missed workout (or a logged workout into a rest day) after the fact. Returns the new settings and swaps.
     */
    fun keepPastSwaps(old: Settings, new: Settings, swaps: Set<Int>, moves: Map<Int, Int>, todayIndex: Int): Pair<Settings, Set<Int>> {
        if (old.blockedDays == new.blockedDays) return new to swaps
        // A swap trades day i with day i + 1; only pairs fully in the past are fixed.
        val kept = swaps + blockedSwaps(old, swaps, moves).filter { it + 1 < todayIndex }
        var settings = new
        repeat(10) {
            val added = blockedSwaps(settings, kept, moves).filter { it + 1 < todayIndex }
            if (added.isEmpty()) return settings to kept
            settings = settings.copy(freeDays = settings.freeDays + added)
        }
        return settings to kept
    }

    /** Your swaps plus the automatic ones for days you can't train. */
    fun effectiveSwaps(settings: Settings, swaps: Set<Int>, moves: Map<Int, Int>): Set<Int> =
        swaps + blockedSwaps(settings, swaps, moves)
}

/**
 * Builds the schedule the runner should follow from the written plan plus their logs.
 *
 * The rules come straight from the plan's "Ground rules" and "Adjusting the plan" sections:
 *  - Missed under a week: carry on from today's date; nothing is made up, and nothing moves onto a rest day.
 *  - Missed 1–2 weeks: repeat the last full week completed, then continue.
 *  - Missed more than 2 weeks before March: drop back two weeks.
 *  - Signs of doing too much (or a miss because of fatigue): make the next week lighter.
 *  - Always: no run more than 10% longer than the longest run in the previous 30 days (Frandsen 2025).
 * The half-marathon week and the taper are never restructured; only the long-run rule applies there.
 */
class Schedule(
    private val logs: Map<Int, DayLog>,
    private val settings: Settings,
    private val today: LocalDate,
    plan: List<PlannedDay> = Plan.days,
    private val injuries: List<Injury> = emptyList(),
) {
    private val _notices = mutableListOf<String>()
    /** Plain-language explanations of any restructuring, oldest first. */
    val notices: List<String> get() = _notices
    val days: List<ScheduledDay>

    init {
        val working = plan.map { ScheduledDay(it, it) }.toMutableList()
        applyMissedTime(working, plan)
        keepBlockedDaysFree(working)
        applyLighterWeeks(working)
        applyInjuries(working)
        applyLongRunRule(working)
        applyRebuild(working)
        days = working
    }

    operator fun get(index: Int): ScheduledDay? = days.getOrNull(index)
    fun on(date: LocalDate): ScheduledDay? = days.getOrNull(Plan.indexOf(date))

    /** Longest run in the 30 days before [date], counting logged runs (or the plan for unlogged past days). */
    fun longestInPrior30(date: LocalDate): Double = longest30(date, days)

    // ---- Missed time ---------------------------------------------------------------------------

    private data class Gap(val first: PlannedDay, val last: PlannedDay) {
        val spanDays: Int get() = ChronoUnit.DAYS.between(first.date, last.date).toInt() + 1
    }

    private fun findGaps(plan: List<PlannedDay>): List<Gap> {
        val gaps = mutableListOf<Gap>()
        var first: PlannedDay? = null
        var last: PlannedDay? = null
        for (d in plan) {
            if (!d.isTrainingDay) continue
            // Injury mode has its own way back (the return-to-run ladder); its days don't count as missed time.
            if (injuries.any { it.covers(d.index) }) continue
            val status = logs[d.index]?.status
            when (status) {
                DayStatus.MISSED -> {
                    if (first == null) first = d
                    last = d
                }
                DayStatus.DONE, DayStatus.PARTIAL -> {
                    if (first != null) gaps += Gap(first, last!!)
                    first = null; last = null
                }
                null -> Unit // unlogged days neither break nor extend a gap
            }
        }
        if (first != null) gaps += Gap(first, last!!)
        return gaps
    }

    private fun weekCompleted(week: Int, plan: List<PlannedDay>): Boolean {
        val training = plan.filter { it.week == week && it.isTrainingDay }
        return training.isNotEmpty() && training.all {
            val s = logs[it.index]?.status
            s == DayStatus.DONE || s == DayStatus.PARTIAL
        }
    }

    private fun applyMissedTime(working: MutableList<ScheduledDay>, plan: List<PlannedDay>) {
        for (gap in findGaps(plan)) {
            if (gap.spanDays < 7) continue
            val resume = gap.last.date.plusDays(1)
            val resumeWeek = Plan.dayOn(resume)?.week ?: continue
            val target = if (resume.dayOfWeek <= DayOfWeek.WEDNESDAY) resumeWeek else resumeWeek + 1
            val gapWeek = gap.first.week
            val beforeMarch = gap.first.date < LocalDate.of(2027, 3, 1)
            val missedText = "You missed ${gap.spanDays} days (${shortDate(gap.first.date)} – ${shortDate(gap.last.date)})."

            if (gap.spanDays > 14 && beforeMarch) {
                val base = maxOf(1, gapWeek - 2)
                val changed = mutableListOf<Int>()
                for ((offset, targetWeek) in listOf(target, target + 1).withIndex()) {
                    if (targetWeek in Plan.protectedWeeks || targetWeek > 24) continue
                    val source = base + offset
                    if (source >= targetWeek) continue
                    replaceWeek(working, plan, targetWeek, source, AdjustmentKind.DROP_BACK,
                        "Dropped back two weeks after missed time: this week follows Week $source.")
                    changed += targetWeek
                }
                _notices += if (changed.isEmpty()) "$missedText Ease back in and let the long-run rule guide your distances."
                else "$missedText Per the plan, you drop back two weeks: Week ${changed.joinToString(" and Week ")} " +
                    "now follow Weeks ${changed.indices.joinToString(" and ") { (base + it).toString() }}. Recheck your goal at the Mar 7 half."
            } else {
                // The half-marathon week is a checkpoint, not a training week to repeat.
                val source = (gapWeek - 1 downTo 1).firstOrNull { it != 20 && weekCompleted(it, plan) }
                    ?: (gapWeek - 1 downTo 1).firstOrNull { it != 20 } ?: 1
                if (target in Plan.protectedWeeks || target > 27 || source >= target) {
                    _notices += "$missedText Carry on with the plan; the long-run rule keeps your distances safe."
                    continue
                }
                replaceWeek(working, plan, target, source, AdjustmentKind.REPEAT_WEEK,
                    "Repeating Week $source, your last full week, after missed time.")
                _notices += "$missedText Per the plan, Week $target repeats Week $source (your last full week), then you continue." +
                    if (gap.spanDays > 14) " With this much time off in the last block, recheck your goal pace." else ""
            }
        }
    }

    private fun replaceWeek(
        working: MutableList<ScheduledDay>, plan: List<PlannedDay>,
        targetWeek: Int, sourceWeek: Int, kind: AdjustmentKind, message: String,
    ) {
        val source = plan.filter { it.week == sourceWeek }.associateBy { it.date.dayOfWeek }
        for (i in working.indices) {
            val sd = working[i]
            if (sd.original.week != targetWeek) continue
            val src = source[sd.date.dayOfWeek] ?: continue
            // Running comes from the source week; strength stays as planned for this date.
            val strengthNote = STRENGTH_NOTE.find(sd.original.text)?.value.orEmpty()
            val text = src.text.replace(STRENGTH_NOTE, "").let { if (src.run.isRun) it + strengthNote else sd.original.text }
            val newDay = sd.day.copy(text = text, miles = src.miles, run = src.run, mpMiles = src.mpMiles)
            if (newDay.miles == sd.day.miles && newDay.run == sd.day.run && newDay.text == sd.day.text) continue
            working[i] = sd.copy(day = newDay, adjustments = sd.adjustments + Adjustment(kind, message))
        }
    }

    /**
     * A repeated or dropped-back week copies another week's days by weekday, which can put a workout back on a day
     * you can't train. Move it to the rest day after it, as the plan itself does.
     */
    private fun keepBlockedDaysFree(working: MutableList<ScheduledDay>) {
        for (i in working.indices) {
            val a = working[i]
            val b = working.getOrNull(i + 1) ?: continue
            if (!a.day.isTrainingDay || !Availability.isBlocked(a.day, settings) || logs[i] != null) continue
            if (b.day.isTrainingDay || Availability.isBlocked(b.day, settings) || logs[i + 1] != null) continue
            working[i] = a.copy(day = a.day.copy(text = b.day.text, miles = b.day.miles, run = b.day.run, strength = b.day.strength,
                mpMiles = b.day.mpMiles))
            working[i + 1] = b.copy(day = b.day.copy(text = a.day.text, miles = a.day.miles, run = a.day.run,
                strength = a.day.strength, mpMiles = a.day.mpMiles))
        }
    }

    // ---- Fatigue -------------------------------------------------------------------------------

    private fun applyLighterWeeks(working: MutableList<ScheduledDay>) {
        val flagged = mutableSetOf<Int>()
        val byWeek = working.groupBy { it.original.week }
        for ((week, wDays) in byWeek) {
            val tiredMiss = wDays.any { logs[it.index]?.missReason == MissReason.TIRED }
            val hardEasyRuns = wDays.count {
                val log = logs[it.index]
                it.day.run.isEasyType && (log?.run?.effort ?: 0) >= 7
            }
            if (tiredMiss || hardEasyRuns >= 3) flagged += week + 1
        }
        for (week in flagged.sorted()) {
            if (week in Plan.lighterWeeks || week in Plan.protectedWeeks || week > 24) continue
            if (working.any { it.original.week == week && it.adjustments.any { a -> a.kind != AdjustmentKind.LONG_RUN_CAP } }) continue
            _notices += "Signs of doing too much last week, so Week $week is about 15% lighter. Take an extra rest day if you need it."
            for (i in working.indices) {
                val sd = working[i]
                if (sd.original.week != week || !sd.day.run.isRun) continue
                val miles = quarter(sd.day.miles * 0.85).coerceAtLeast(1.0)
                working[i] = sd.copy(
                    day = sd.day.copy(miles = miles, text = rewriteMiles(sd.day.text, miles)),
                    adjustments = sd.adjustments + Adjustment(
                        AdjustmentKind.LIGHTER_WEEK,
                        "Lighter week: ${formatMiles(sd.day.miles)} → ${formatMiles(miles)} mi. " +
                            if (sd.day.run.isKey) "Keep the hard part; trim the warm-up and cool-down." else "Keep it easy.",
                    ),
                )
            }
        }
    }

    // ---- Injury mode ---------------------------------------------------------------------------

    /** Run days inside an injury become cross-training; strength stays (without the forefoot moves, in the UI). */
    private fun applyInjuries(working: MutableList<ScheduledDay>) {
        for (inj in injuries) {
            val end = minOf(inj.endDay ?: working.size, working.size)
            for (i in maxOf(0, inj.startDay) until end) {
                val sd = working[i]
                val d = sd.day
                if (!d.run.isRun || logs[i]?.run != null) continue
                val strengthNote = STRENGTH_NOTE.find(d.text)?.value.orEmpty()
                val text = "${InjuryMode.CROSS_PREFIX} no running. Cross-train ~${InjuryMode.crossMinutes(d.miles)} min instead " +
                    "(cycling, pool running or swimming), only if it's pain-free." + strengthNote
                working[i] = sd.copy(
                    day = d.copy(run = RunKind.NONE, miles = 0.0, mpMiles = 0.0, text = text),
                    adjustments = sd.adjustments + Adjustment(AdjustmentKind.INJURY,
                        "Running paused (injury mode from ${shortDate(Plan.start.plusDays(inj.startDay.toLong()))}). " +
                            "The plan had: ${d.text.replace(STRENGTH_NOTE, "").trim()}"),
                )
            }
        }
    }

    /**
     * After an injury, hard sessions run easy until your longest run in the last 30 days is back to what it was
     * before the injury: "volume before speed" (Warden 2021; George 2024). Then the hard sessions come back. Also
     * says honestly how far the long runs can build before the taper.
     */
    private fun applyRebuild(working: MutableList<ScheduledDay>) {
        for (inj in injuries) {
            val end = inj.endDay ?: continue
            val start = working.getOrNull(inj.startDay) ?: continue
            val before = longest30(start.date, working)
            var converted = 0
            for (i in end until working.size) {
                val sd = working[i]
                val d = sd.day
                if (!d.run.isKey || d.run == RunKind.HALF_RACE || d.run == RunKind.RACE || logs[i] != null) continue
                if (longest30(d.date, working) >= before - 0.01) break
                val strengthNote = STRENGTH_NOTE.find(d.text)?.value.orEmpty()
                working[i] = sd.copy(
                    day = d.copy(run = RunKind.EASY, mpMiles = 0.0, text = "${formatMiles(d.miles)} mi easy$strengthNote"),
                    adjustments = sd.adjustments + Adjustment(AdjustmentKind.REBUILD,
                        "Easy instead of ${d.run.title.lowercase()} while your distance rebuilds after the injury " +
                            "(distance before speed). Hard sessions come back once your longest run is back to ${formatMiles(before)} mi."),
                )
                converted++
            }
            val off = end - inj.startDay
            val peakPlan = Plan.days.filter { it.week < 25 }.maxOf { it.miles }
            val peak = working.filter { it.original.week < 25 && it.index >= end && it.day.run.isRun && it.day.run != RunKind.HALF_RACE }
                .maxOfOrNull { it.day.miles }
            _notices += "Back from injury mode after $off days without normal running. The long-run rule rebuilds your distance " +
                "from your walk-runs" + (if (converted > 0) ", and $converted hard session${if (converted == 1) "" else "s"} run easy until it has" else "") +
                "." + (if (peak != null && peak < peakPlan - 0.01) " If every run goes as planned, your longest run before the taper reaches " +
                "${formatMiles(peak)} mi, not the plan's ${formatMiles(peakPlan)}. That makes the goal pace less likely; the Mar 7 half " +
                "will show where you are, and it resets your marathon pace." else "") + halfWarning(working, end)
        }
    }

    /** The half is never shortened by the long-run rule; after an injury, say so if it's a big jump. */
    private fun halfWarning(working: List<ScheduledDay>, end: Int): String {
        val half = working.firstOrNull { it.index >= end && it.day.run == RunKind.HALF_RACE } ?: return ""
        val longest = longest30(half.date, working)
        if (HALF_MILES <= longest * 1.10 + 0.01) return ""
        return " Your longest run in the 30 days before the ${shortDate(half.date)} half would be ${formatMiles(longest)} mi, so " +
            "racing 13.1 is a much bigger jump than the long-run rule's 10% (Frandsen 2025). Run it at an easy effort, or skip " +
            "it, unless your doctor or PT is happy for you to race."
    }

    // ---- Long-run rule -------------------------------------------------------------------------

    private fun applyLongRunRule(working: MutableList<ScheduledDay>) {
        for (i in working.indices) {
            val sd = working[i]
            val d = sd.day
            if (!d.run.isRun || d.run == RunKind.RACE || d.run == RunKind.HALF_RACE) continue
            val log = logs[d.index]
            if (log != null || d.date < today) {
                // Logged or past: keep whatever distance the schedule asked for at the time.
                val planned = log?.plannedMiles
                if (planned != null && planned < d.miles - 0.01) {
                    working[i] = sd.copy(
                        day = d.copy(miles = planned, text = rewriteMiles(d.text, planned)),
                        adjustments = sd.adjustments + Adjustment(AdjustmentKind.LONG_RUN_CAP,
                            "Shortened from ${formatMiles(d.miles)} to ${formatMiles(planned)} mi by the long-run rule."),
                    )
                }
                continue
            }
            val longest = longest30(d.date, working)
            val cap = longest * 1.10
            if (d.miles <= cap + 0.01) continue
            val miles = floor(cap * 4) / 4.0
            if (miles < 1.0 || miles >= d.miles) continue
            working[i] = sd.copy(
                day = d.copy(miles = miles, text = rewriteMiles(d.text, miles)),
                adjustments = sd.adjustments + Adjustment(
                    AdjustmentKind.LONG_RUN_CAP,
                    "Shortened from ${formatMiles(d.miles)} to ${formatMiles(miles)} mi. Your longest run in the last 30 days " +
                        "was ${formatMiles(longest)} mi, and no run should be more than 10% longer than that " +
                        "(runs 10–30% longer had a 64% higher injury rate — Frandsen 2025)." +
                        if (d.run.isKey) " Keep the hard part; trim the easy miles." else "",
                ),
            )
        }
    }

    private fun longest30(date: LocalDate, working: List<ScheduledDay>): Double {
        // Days are contiguous, so the 30-day window is a slice of indices.
        val idx = Plan.indexOf(date)
        val from = idx - 30
        var longest = if (from < 0) settings.preplanLongestMiles else 0.0
        for (i in maxOf(0, from) until minOf(idx, working.size)) longest = maxOf(longest, milesRun(working[i]))
        return longest
    }

    /** Actual miles for a logged day; plan miles for days not yet logged (assumed done as planned). */
    private fun milesRun(sd: ScheduledDay): Double {
        val inj = injuries.firstOrNull { it.covers(sd.index) }
        if (inj != null && logs[sd.index]?.run == null) {
            // Running paused: only walk-runs count.
            return inj.sessions.filter { it.dayIndex == sd.index }.sumOf { InjuryMode.sessionMiles(it) }
        }
        val log = logs[sd.index] ?: return if (sd.day.run.isRun) sd.day.miles else 0.0
        if (log.status == DayStatus.MISSED) return 0.0
        return log.run?.distance ?: if (log.status == DayStatus.DONE && sd.day.run.isRun) sd.day.miles else 0.0
    }
}

private const val HALF_MILES = 13.1

/** The " + Strength (15–20 min)" part of a plan day's text. */
val STRENGTH_NOTE = Regex("""\s*\+\s*Strength(,\s*light)?\s*\([^)]*\)(,\s*last heavy session)?""")

internal fun quarter(x: Double): Double = (x * 4).roundToInt() / 4.0

/** Replaces the leading "N mi" of a workout description with the new distance. */
internal fun rewriteMiles(text: String, miles: Double): String {
    val re = Regex("""^\d+(\.\d+)?\s*mi\b""")
    return if (re.containsMatchIn(text)) text.replaceFirst(re, "${formatMiles(miles)} mi") else text
}

fun shortDate(d: LocalDate): String =
    "${d.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }} ${d.dayOfMonth}"
