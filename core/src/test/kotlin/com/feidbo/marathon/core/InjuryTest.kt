package com.feidbo.marathon.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Injury mode (Injury.kt; docs/evidence/injury.md). */
class InjuryTest {
    private val dec14 = Plan.indexOf(LocalDate.of(2026, 12, 14))
    private val foot = Injury(startDay = dec14, area = "Left foot")
    private fun checks(from: Int, n: Int, pain: Int = 0, tender: Boolean = false) =
        (from until from + n).map { FootCheck(it, pain, tender) }

    /** Every level done pain-free on alternate days from [start]. */
    private fun fullLadder(start: Int): List<WalkRunLog> =
        InjuryMode.ladder.flatMap { l -> List(l.repeats) { l.number } }.mapIndexed { k, level -> WalkRunLog(start + 2 * k, level, true) }

    @Test fun runDaysBecomeCrossTrainingAndStrengthStays() {
        val s = Schedule(emptyMap(), Settings(), LocalDate.of(2026, 12, 14), injuries = listOf(foot))
        val mon = s[dec14]!!
        assertEquals(RunKind.EASY, mon.original.run)
        assertEquals(RunKind.NONE, mon.day.run)
        assertEquals(0.0, mon.day.miles, 0.0)
        assertEquals(StrengthKind.PHASE2, mon.day.strength)               // strength stays
        assertTrue(mon.day.text.startsWith(InjuryMode.CROSS_PREFIX))
        assertTrue(mon.adjustments.any { it.kind == AdjustmentKind.INJURY })
        // A strength day says so, rather than only "Running paused" (which read like a day off).
        assertEquals("Strength · running paused", workoutTitle(mon.day))
        val crossOnly = s.days.drop(dec14).first { it.day.text.startsWith(InjuryMode.CROSS_PREFIX) && !it.day.strength.isPlanned }
        assertEquals("Running paused", workoutTitle(crossOnly.day))
        assertEquals(RunKind.NONE, s[dec14 + 2]!!.day.run)                // Wed hills: no running
        // Nothing before the injury changes, and no run is left anywhere after it while it's on.
        assertEquals(Plan.days[dec14 - 1].run, s[dec14 - 1]!!.day.run)
        assertTrue(s.days.drop(dec14).none { it.day.run.isRun })
        // Pausing isn't missed time: no repeat or drop-back weeks.
        assertTrue(s.days.none { sd -> sd.adjustments.any { it.kind == AdjustmentKind.REPEAT_WEEK || it.kind == AdjustmentKind.DROP_BACK } })
    }

    @Test fun aRunAlreadyLoggedInsideTheInjuryIsKept() {
        val logs = mapOf(dec14 to DayLog(dec14, DayStatus.PARTIAL, RunLog(1.5, pain = true)))
        val s = Schedule(logs, Settings(), LocalDate.of(2026, 12, 14), injuries = listOf(foot))
        assertEquals(RunKind.EASY, s[dec14]!!.day.run)
    }

    @Test fun crossTrainingMatchesTheRunsTime() {
        assertEquals(35, InjuryMode.crossMinutes(3.0))    // 3 × 12:22 ≈ 37 → 35
        assertEquals(60, InjuryMode.crossMinutes(5.0))    // ≈ 62 → 60
        assertEquals(80, InjuryMode.crossMinutes(6.5))
    }

    @Test fun fivePainFreeDaysInARowUnlockTheLadder() {
        assertEquals(0, InjuryMode.painFreeStreak(foot, dec14))
        val four = foot.copy(checks = checks(dec14, 2, pain = 3) + checks(dec14 + 2, 4))
        assertEquals(4, InjuryMode.painFreeStreak(four, dec14 + 5))
        assertFalse(InjuryMode.canStartLadder(four, dec14 + 5))
        val five = four.copy(checks = four.checks + FootCheck(dec14 + 6, 0))
        assertEquals(5, InjuryMode.painFreeStreak(five, dec14 + 6))
        assertTrue(InjuryMode.canStartLadder(five, dec14 + 6))
        // Today's check-in not in yet: count up to yesterday.
        assertEquals(5, InjuryMode.painFreeStreak(five, dec14 + 7))
        // ...but the ladder waits for today's check-in.
        assertFalse(InjuryMode.canStartLadder(five, dec14 + 7))
        // A missing day breaks the run: the count is of days you checked.
        val gap = foot.copy(checks = checks(dec14, 2) + checks(dec14 + 3, 3))
        assertEquals(3, InjuryMode.painFreeStreak(gap, dec14 + 5))
    }

    @Test fun aTenderSpotNeedsAClinicianBeforeRunning() {
        val inj = foot.copy(checks = listOf(FootCheck(dec14, 4, tender = true)) + checks(dec14 + 1, 5))
        assertTrue(inj.everTender)
        assertEquals(5, InjuryMode.painFreeStreak(inj, dec14 + 5))
        assertFalse(InjuryMode.canStartLadder(inj, dec14 + 5))
        assertTrue(InjuryMode.canStartLadder(inj.copy(cleared = true), dec14 + 5))
    }

    @Test fun eachLevelTwiceThenUpAndPainStepsBack() {
        val start = dec14 + 7
        var inj = foot.copy(checks = checks(dec14, 30), ladderDay = start)
        assertEquals(InjuryPhase.LADDER, InjuryMode.phase(inj))
        assertEquals(0, InjuryMode.ladderState(inj).level)
        // Walking test once, then level 1 twice → level 2.
        inj = inj.copy(sessions = listOf(WalkRunLog(start, 0, true), WalkRunLog(start + 2, 1, true), WalkRunLog(start + 4, 1, true)))
        assertEquals(2, InjuryMode.ladderState(inj).level)
        // Level 2 hurt: back to level 1, and no running until a pain-free check-in after it.
        inj = inj.copy(sessions = inj.sessions + WalkRunLog(start + 6, 2, false))
        var st = InjuryMode.ladderState(inj)
        assertEquals(1, st.level)
        assertEquals(1, st.stepBacks)
        assertFalse(st.needsRest)   // the next day's check-in (in the 30 above) is already pain-free
        val sore = inj.copy(checks = inj.checks.filter { it.dayIndex <= start + 6 })
        assertTrue(InjuryMode.ladderState(sore).needsRest)
        // Pain the next morning counts as the session hurting too.
        val nextDay = inj.copy(
            sessions = inj.sessions.dropLast(1) + WalkRunLog(start + 6, 2, true),
            checks = inj.checks.filter { it.dayIndex < start + 7 } + FootCheck(start + 7, 2),
        )
        st = InjuryMode.ladderState(nextDay)
        assertEquals(1, st.level)
        assertTrue(st.needsRest)
    }

    @Test fun theWholeLadderTakesAboutFourToSixWeeks() {
        val start = dec14 + 7
        val n = InjuryMode.ladder.sumOf { it.repeats }
        val sessions = fullLadder(start)
        val inj = foot.copy(checks = checks(dec14, 80), ladderDay = start, sessions = sessions)
        assertTrue(InjuryMode.ladderState(inj).complete)
        assertEquals(InjuryPhase.READY, InjuryMode.phase(inj))
        val days = 2 * (n - 1) + 1
        assertTrue("$days days", days in 28..42)   // Kahanov 2015: back to pre-injury running over 3–6 weeks
        // The published start: two short runs with ~1-minute walks, growing 1–2 minutes a step (George 2024).
        val runs = InjuryMode.ladder.drop(1)
        assertEquals(2, runs.first().reps); assertEquals(1, runs.first().runMin)
        runs.zipWithNext().forEach { (a, b) -> if (b.reps > 1) assertTrue(b.runMin - a.runMin in 0..2) }
        assertEquals(30, runs.last().runMinutes)
    }

    @Test fun adviceFollowsTheRules() {
        val mon = Plan.days[dec14]                 // 3 mi easy + strength
        val tue = Plan.days[dec14 + 1]             // rest
        assertEquals(InjuryAdvice.Kind.CHECK_IN, InjuryMode.advice(foot, mon).kind)
        val checked = foot.copy(checks = checks(dec14, 10))
        assertEquals(InjuryAdvice.Kind.CROSS_TRAIN, InjuryMode.advice(checked, mon).kind)
        assertEquals(InjuryAdvice.Kind.REST, InjuryMode.advice(checked, tue).kind)
        assertEquals(InjuryAdvice.Kind.BLOCKED, InjuryMode.advice(checked, tue, blocked = true).kind)
        // On the ladder: walk-run today, then an off day tomorrow (alternate days).
        val ladder = checked.copy(ladderDay = dec14 + 5)
        val day5 = Plan.days[dec14 + 5]
        assertEquals(InjuryAdvice.Kind.WALK_RUN, InjuryMode.advice(ladder, day5).kind)
        val after = ladder.copy(sessions = listOf(WalkRunLog(dec14 + 5, 0, true)))
        assertEquals(InjuryAdvice.Kind.SESSION_DONE, InjuryMode.advice(after, day5).kind)
        val next = InjuryMode.advice(after, Plan.days[dec14 + 6])
        assertTrue(next.kind == InjuryAdvice.Kind.OFF_DAY || next.kind == InjuryAdvice.Kind.CROSS_TRAIN)
        assertEquals(InjuryAdvice.Kind.WALK_RUN, InjuryMode.advice(after, Plan.days[dec14 + 7]).kind)
        // Any pain in today's check-in: no running today.
        val sore = after.copy(checks = after.checks.filter { it.dayIndex != dec14 + 7 } + FootCheck(dec14 + 7, 1))
        assertTrue(InjuryMode.advice(sore, Plan.days[dec14 + 7]).kind != InjuryAdvice.Kind.WALK_RUN)
    }

    @Test fun backOnThePlanDistanceRebuildsBeforeSpeed() {
        val start = dec14 + 7
        val n = InjuryMode.ladder.sumOf { it.repeats }
        val sessions = fullLadder(start)
        val end = sessions.last().dayIndex + 1
        val inj = foot.copy(checks = checks(dec14, 80), ladderDay = start, sessions = sessions, endDay = end)
        val today = Plan.start.plusDays(end.toLong())
        val s = Schedule(emptyMap(), Settings(), today, injuries = listOf(inj))
        // Walk-run miles feed the long-run rule: the first runs back are short.
        val lastLadderMiles = InjuryMode.sessionMiles(sessions.last())
        assertTrue(lastLadderMiles in 2.0..3.0)
        val firstRun = s.days.drop(end).first { it.day.run.isRun }
        assertTrue("${firstRun.day.miles}", firstRun.day.miles <= lastLadderMiles * 1.1 + 0.01)
        // Hard sessions run easy at first, then come back.
        val rebuilt = s.days.filter { sd -> sd.adjustments.any { it.kind == AdjustmentKind.REBUILD } }
        assertTrue(rebuilt.isNotEmpty())
        assertTrue(rebuilt.all { it.day.run == RunKind.EASY && it.original.run.isKey })
        assertTrue(s.days.drop(rebuilt.last().index + 1).any { it.day.run.isKey && it.day.run != RunKind.RACE && it.day.run != RunKind.HALF_RACE })
        // And the app says honestly what the break costs.
        val notice = s.notices.single { it.startsWith("Back from injury mode") }
        // Back on Jan 23 with a 7.5-mile longest run before Mar 7: the half gets a warning.
        assertTrue(notice, notice.contains("Mar 7 half would be 7.5 mi"))
        // Days inside the injury stay cross-training in the history.
        assertEquals(RunKind.NONE, s[dec14]!!.day.run)
        assertTrue(s.days.drop(end).take(7).any { it.day.run.isRun })
    }

    @Test fun recoveryWorkEarnsXp() {
        val today = LocalDate.of(2026, 12, 16)
        val s = Schedule(emptyMap(), Settings(), today, injuries = listOf(foot))
        val without = computeProgress(s, emptyMap(), emptySet(), today)
        val with = computeProgress(s, emptyMap(), emptySet(), today, recoveryDays = setOf(dec14))
        assertEquals(Game.CALF_XP, with.xp - without.xp)
    }

    @Test fun noCalfRaisesOrHopsWhileInjured() {
        val opts = InjuryMode.sessionOptions(CalfStatus(), injured = true)
        val session = strengthSession(StrengthKind.PHASE2, opts)!!
        assertTrue(session.items.none { it.exercise.calf || it.exercise.id == Exercises.pogoHops.id })
        assertTrue(session.items.any { it.exercise.id == Exercises.splitSquat.id })
        val normal = strengthSession(StrengthKind.PHASE2, InjuryMode.sessionOptions(CalfStatus(), injured = false))!!
        assertTrue(normal.items.any { it.exercise.calf })
        assertNull(foot.endDay)
    }
}
