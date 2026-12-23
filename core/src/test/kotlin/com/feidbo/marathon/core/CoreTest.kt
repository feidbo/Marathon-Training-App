package com.feidbo.marathon.core

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlanDataTest {
    @Test fun planMatchesDocument() {
        val days = Plan.days
        assertEquals(192, days.size)
        assertEquals(LocalDate.of(2026, 10, 16), days.first().date)
        assertEquals(RunKind.RACE, days.last().run)
        assertEquals(26.2, days.last().miles, 0.0)
        // Every Tuesday is a rest day.
        assertTrue(days.filter { it.date.dayOfWeek.value == 2 }.all { it.run == RunKind.REST })
        // Peak week is 41 miles.
        assertEquals(41.0, Plan.weekDays(24).sumOf { it.miles }, 0.001)
        assertEquals(20.0, days.first { it.date == LocalDate.of(2027, 4, 4) }.miles, 0.0)
    }

    @Test fun strengthDaysFollowThePhases() {
        val d = { y: Int, m: Int, dd: Int -> Plan.dayOn(LocalDate.of(y, m, dd))!! }
        assertEquals(StrengthKind.LEARN, d(2026, 10, 16).strength)
        assertEquals(StrengthKind.PHASE1, d(2026, 10, 19).strength)
        assertEquals(StrengthKind.PHASE2, d(2026, 12, 14).strength)
        assertEquals(StrengthKind.PHASE3, d(2027, 2, 8).strength)
        assertEquals(StrengthKind.ABS, d(2027, 2, 11).strength)   // abs twice a week (Nov 28 2026)
        assertEquals(StrengthKind.LIGHT, d(2027, 3, 1).strength)
        assertEquals(StrengthKind.ABS, d(2027, 3, 8).strength)    // abs only; no leg work after the half
        assertEquals(StrengthKind.PHASE3, d(2027, 3, 11).strength)
        assertEquals(StrengthKind.LIGHT, d(2027, 4, 12).strength)
        assertEquals(StrengthKind.NONE, d(2027, 4, 19).strength)
    }

    @Test fun marathonPaceMilesParsed() {
        assertEquals(4.0, Plan.dayOn(LocalDate.of(2027, 1, 27))!!.mpMiles, 0.0)
        assertEquals(3.0, Plan.dayOn(LocalDate.of(2027, 2, 21))!!.mpMiles, 0.0)
        assertEquals(8.0, Plan.dayOn(LocalDate.of(2027, 3, 28))!!.mpMiles, 0.0)
    }
}

class PaceTest {
    @Test fun riegelMatchesPlanTable() {
        // 2:09:30 half -> 4:30:00 (10:18/mi) in the plan's table.
        val m = Paces.riegelMarathonSec(2 * 3600 + 9 * 60 + 30)
        assertTrue(kotlin.math.abs(m - (4 * 3600 + 30 * 60)) < 30)
        assertTrue(kotlin.math.abs(Paces.paceForMarathon(4 * 3600 + 30 * 60) - 618) <= 1)
    }

    @Test fun parsing() {
        assertEquals(618, parsePace("10:18"))
        assertEquals(null, parsePace("10:75"))
        assertEquals(7770, parseDuration("2:09:30"))
        assertEquals("10:18", formatPace(618))
        assertEquals("3.75", formatMiles(3.75))
        assertEquals("4", formatMiles(4.0))
    }
}

class ScheduleTest {
    private val settings = Settings()

    private fun done(day: PlannedDay, miles: Double = day.miles) =
        DayLog(day.index, DayStatus.DONE, run = if (day.run.isRun) RunLog(miles) else null)

    private fun missed(day: PlannedDay, reason: MissReason = MissReason.BUSY) =
        DayLog(day.index, DayStatus.MISSED, missReason = reason)

    @Test fun followingThePlanChangesNothing() {
        val today = LocalDate.of(2027, 4, 1)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate { it.index to done(it) }
        val s = Schedule(logs, settings, today)
        assertTrue(s.days.none { it.isAdjusted })
        assertTrue(s.notices.isEmpty())
    }

    @Test fun freshPlanHasNoAdjustments() {
        val s = Schedule(emptyMap(), settings, LocalDate.of(2026, 10, 17))
        assertTrue(s.days.none { it.isAdjusted })
    }

    @Test fun shortMissCarriesOnButLongRunRuleApplies() {
        // Miss the Sunday 5.5 mi long run (Dec 6); the next week's 6 mi long run must respect the 10% rule.
        val today = LocalDate.of(2026, 12, 7)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date == LocalDate.of(2026, 12, 6)) missed(it) else done(it)
        }
        val s = Schedule(logs, settings, today)
        assertTrue(s.notices.isEmpty())
        val sunday = s.on(LocalDate.of(2026, 12, 13))!!
        // Longest in prior 30 days is 5 mi (Nov 29) -> cap 5.5.
        assertEquals(5.5, sunday.day.miles, 0.0)
        assertEquals(AdjustmentKind.LONG_RUN_CAP, sunday.adjustments.single().kind)
    }

    @Test fun missingOneToTwoWeeksRepeatsLastFullWeek() {
        // Weeks 1–5 done, then sick Nov 23 – Dec 6 (weeks 6 and 7). Week 8 should repeat week 5.
        val today = LocalDate.of(2026, 12, 7)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date >= LocalDate.of(2026, 11, 23)) missed(it, MissReason.SICK_SYSTEMIC) else done(it)
        }
        val s = Schedule(logs, settings, today)
        assertEquals(1, s.notices.size)
        assertTrue(s.notices[0], s.notices[0].contains("Week 8 repeats Week 5"))
        val wed = s.on(LocalDate.of(2026, 12, 9))!!
        assertEquals(Plan.dayOn(LocalDate.of(2026, 11, 18))!!.text, wed.day.text)
        assertTrue(wed.adjustments.any { it.kind == AdjustmentKind.REPEAT_WEEK })
        // Strength stays as planned.
        assertEquals(StrengthKind.PHASE1, s.on(LocalDate.of(2026, 12, 7))!!.day.strength)
        // Tuesday stays rest.
        assertEquals(RunKind.REST, s.on(LocalDate.of(2026, 12, 8))!!.day.run)
    }

    @Test fun missingMoreThanTwoWeeksDropsBackTwoWeeks() {
        // Weeks 1–12 done, then miss Jan 11 – Jan 31 (weeks 13–15). Resume Feb 1 (week 16).
        val today = LocalDate.of(2027, 2, 1)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date >= LocalDate.of(2027, 1, 11)) missed(it) else done(it)
        }
        val s = Schedule(logs, settings, today)
        assertTrue(s.notices.single(), s.notices.single().contains("drop back two weeks"))
        val sun16 = s.on(LocalDate.of(2027, 2, 7))!!
        assertTrue(sun16.adjustments.any { it.kind == AdjustmentKind.DROP_BACK })
        // Week 16 follows week 11; week 17 follows week 12.
        assertEquals(Plan.dayOn(LocalDate.of(2027, 1, 3))!!.miles.coerceAtMost(sun16.day.miles), sun16.day.miles, 0.0)
        // Nothing jumps more than 10% over the last 30 days.
        s.days.filter { it.date >= today && it.day.run.isRun && it.day.run != RunKind.RACE && it.day.run != RunKind.HALF_RACE }
            .forEach { assertTrue("${it.date} ${it.day.miles}", it.day.miles <= s.longestInPrior30(it.date) * 1.1 + 0.01) }
    }

    @Test fun halfMarathonWeekIsNeverCopied() {
        val today = LocalDate.of(2027, 3, 22)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date >= LocalDate.of(2027, 3, 8)) missed(it) else done(it)
        }
        val s = Schedule(logs, settings, today)
        assertTrue(s.notices.single(), s.notices.single().contains("Week 23 repeats Week 19"))
        assertTrue(s.days.filter { it.date >= today }.none { it.day.run == RunKind.HALF_RACE })
        // Strength notes follow the target date, not the copied week.
        assertTrue(s.on(LocalDate.of(2027, 3, 22))!!.day.text.contains("Strength (15 min)"))
        assertFalse(s.on(LocalDate.of(2027, 3, 25))!!.day.text.contains("Strength"))
    }

    @Test fun taperIsNeverRestructured() {
        val today = LocalDate.of(2027, 4, 12)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date >= LocalDate.of(2027, 3, 29)) missed(it) else done(it)
        }
        val s = Schedule(logs, settings, today)
        assertTrue(s.days.filter { it.original.week >= 25 }.none { a -> a.adjustments.any { it.kind == AdjustmentKind.REPEAT_WEEK } })
        // The race is never shortened.
        assertEquals(26.2, s.days.last().day.miles, 0.0)
    }

    @Test fun tiredMissMakesNextWeekLighter() {
        val today = LocalDate.of(2026, 11, 25)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to if (it.date == LocalDate.of(2026, 11, 23)) missed(it, MissReason.TIRED) else done(it)
        }
        val s = Schedule(logs, settings, today)
        val week7 = s.days.filter { it.original.week == 7 && it.day.run.isRun }
        assertTrue(week7.all { sd -> sd.adjustments.any { it.kind == AdjustmentKind.LIGHTER_WEEK } })
        assertTrue(week7.sumOf { it.day.miles } < 20.0 * 0.9)
    }

    @Test fun adjustedDistanceSticksAfterLogging() {
        // Dec 13's long run was capped at 5.5; once logged (and in the past) it should still read 5.5.
        val logs = Plan.days.filter { it.date < LocalDate.of(2026, 12, 7) && it.isTrainingDay }.associate {
            it.index to if (it.date == LocalDate.of(2026, 12, 6)) missed(it) else done(it)
        }.toMutableMap()
        val dec13 = Plan.dayOn(LocalDate.of(2026, 12, 13))!!
        logs[dec13.index] = DayLog(dec13.index, DayStatus.DONE, RunLog(5.5), plannedMiles = 5.5)
        val later = Schedule(logs, settings, LocalDate.of(2026, 12, 20))
        assertEquals(5.5, later.on(dec13.date)!!.day.miles, 0.0)
    }

    @Test fun repeatedWeekStaysAfterLogging() {
        val today = LocalDate.of(2026, 12, 10)
        val logs = Plan.days.filter { it.date < LocalDate.of(2026, 12, 7) && it.isTrainingDay }.associate {
            it.index to if (it.date >= LocalDate.of(2026, 11, 23)) missed(it, MissReason.SICK_SYSTEMIC) else done(it)
        }.toMutableMap()
        val wed = Plan.dayOn(LocalDate.of(2026, 12, 9))!!
        logs[wed.index] = DayLog(wed.index, DayStatus.DONE, RunLog(3.5))
        val s = Schedule(logs, settings, today)
        assertEquals(Plan.dayOn(LocalDate.of(2026, 11, 18))!!.text, s.on(wed.date)!!.day.text)
    }

    @Test fun preplanLongestRunCapsWeekZero() {
        val s = Schedule(emptyMap(), Settings(preplanLongestMiles = 2.5), LocalDate.of(2026, 10, 17))
        val sunday = s.on(LocalDate.of(2026, 10, 18))!!
        assertEquals(2.75, sunday.day.miles, 0.0)
    }
}

class FeedbackTest {
    private val settings = Settings()
    private val easyDay = Plan.dayOn(LocalDate.of(2026, 10, 21))!! // 3 mi easy

    @Test fun easyFastPaceAloneIsNotAWarning() {
        // Pace alone no longer flags "too fast" (decisions §5): with no effort/HR it's an info prompt.
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 10 * 60 + 30), settings, 3.75)
        assertTrue(tips.none { it.level == TipLevel.WARN })
        assertTrue(tips.any { it.level == TipLevel.INFO && it.text.contains("full sentences") })
    }

    @Test fun easyFastPaceWithEasyEffortTrustsEffort() {
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 10 * 60 + 30, effort = 3), settings, 3.75)
        assertTrue(tips.none { it.level == TipLevel.WARN })
        assertTrue(tips.any { it.text.contains("trust that") })
    }

    @Test fun easyWithHrAboveCapWarns() {
        val capped = settings.copy(easyHrCap = 150)
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 10 * 60 + 30, effort = 3, avgHr = 158), capped, 3.75)
        assertTrue(tips.any { it.level == TipLevel.WARN && it.text.contains("above your easy cap") })
        val ok = runFeedback(easyDay, RunLog(3.0, paceSec = 10 * 60 + 30, effort = 3, avgHr = 141), capped, 3.75)
        assertTrue(ok.none { it.level == TipLevel.WARN })
    }

    @Test fun easyEffortFiveWarns() {
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 12 * 60, effort = 5), settings, 3.75)
        assertTrue(tips.any { it.level == TipLevel.WARN && it.text.contains("above easy") })
    }

    @Test fun suggestsHrCapWhenEasyAndNoCap() {
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 12 * 60, effort = 3, avgHr = 139), settings, 3.75)
        assertTrue(tips.any { it.text.contains("~139") })
    }

    @Test fun easyInZoneIsGreat() {
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 12 * 60 + 20), settings, 3.75)
        assertTrue(tips.all { it.level == TipLevel.GREAT })
    }

    @Test fun tooLongWarnsAboutLongRunRule() {
        val tips = runFeedback(easyDay, RunLog(6.0, paceSec = 12 * 60 + 20), settings, 3.75)
        assertTrue(tips.any { it.level == TipLevel.WARN && it.text.contains("10%") })
    }

    @Test fun typoPaceFlagged() {
        val tips = runFeedback(easyDay, RunLog(3.0, paceSec = 2 * 60), settings, 3.75)
        assertEquals(TipLevel.WARN, tips.single().level)
    }

    @Test fun marathonPaceTooFast() {
        val mpDay = Plan.dayOn(LocalDate.of(2027, 1, 27))!!
        val tips = runFeedback(mpDay, RunLog(7.0, paceSec = 11 * 60, segmentPaceSec = 9 * 60 + 40), settings, 10.0)
        assertTrue(tips.any { it.level == TipLevel.WARN && it.text.contains("faster than goal") })
    }

    @Test fun personalRecordDetected() {
        val mon = Plan.dayOn(LocalDate.of(2026, 10, 19))!!
        val thu = Plan.dayOn(LocalDate.of(2026, 10, 22))!!
        val logs = mapOf(mon.index to DayLog(mon.index, DayStatus.DONE, strength = listOf(ExerciseLog("leg_press", listOf(SetLog(100.0, 12)), rir = 3))))
        val prs = personalRecords(thu.index, listOf(ExerciseLog("leg_press", listOf(SetLog(110.0, 12)), rir = 3)), logs)
        assertEquals("leg_press", prs.single().id)
        assertTrue(personalRecords(mon.index, logs[mon.index]!!.strength, logs).isEmpty())
    }

    @Test fun strengthTooHeavyAndTooLight() {
        val rx = strengthSession(StrengthKind.PHASE1)!!.items.first()
        val heavy = strengthFeedback(rx, ExerciseLog(rx.exercise.id, listOf(SetLog(200.0, 8), SetLog(200.0, 7))), null, StrengthKind.PHASE1)
        assertTrue(heavy.any { it.text.contains("Too heavy") })
        val light = strengthFeedback(rx, ExerciseLog(rx.exercise.id, listOf(SetLog(50.0, 20), SetLog(50.0, 20))), null, StrengthKind.PHASE1)
        assertTrue(light.any { it.text.contains("too light") })
        val jump = strengthFeedback(rx, ExerciseLog(rx.exercise.id, listOf(SetLog(150.0, 12), SetLog(150.0, 12))),
            ExerciseLog(rx.exercise.id, listOf(SetLog(100.0, 12))), StrengthKind.PHASE1)
        assertTrue(jump.any { it.text.contains("Big jump") })
    }

}

class ProgressionTest {
    private val p1 = strengthSession(StrengthKind.PHASE1)!!
    private val squat = p1.items.first { it.exercise.id == "split_squat" }
    private val calf = p1.items.first { it.exercise.id == "calf_raise_straight" }
    private val crunch = p1.items.first { it.exercise.id == "crunch_weighted" }
    private val legRaise = p1.items.first { it.exercise.id == "roman_chair_leg_raise" }
    private val curl = Prescription(Exercises.curlUp, 2, 12, "10–15")   // retired, but load advice still works
    private val pull = p1.items.first { it.exercise.inverted }
    private fun day(y: Int, m: Int, d: Int) = Plan.dayOn(LocalDate.of(y, m, d))!!
    private fun entry(day: PlannedDay, id: String, w: Double, reps: List<Int>, rir: Int? = null, feel: Feel? = null,
                      perSide: Boolean = false, bodyweight: Boolean = false) =
        ExerciseHistoryEntry(day.index, day.strength, ExerciseLog(id, reps.map { SetLog(w, it) }, feel, rir, perSide, bodyweight))

    private val mon = day(2026, 10, 19)
    private val thu = day(2026, 10, 22)
    private val nextMon = day(2026, 10, 26)

    @Test fun phase1PrescriptionMatchesDecisions() {
        assertEquals(3, squat.sets); assertEquals(10, squat.reps); assertEquals("8–10/leg", squat.repsShown)
        // Your system (Nov 28 2026): one calf exercise and two ab exercises, 3 sets, the last to failure.
        for (rx in listOf(calf, crunch, legRaise)) { assertEquals(3, rx.sets); assertTrue(rx.toFailure) }
        assertEquals(20, calf.reps); assertEquals("20/leg, last set to failure", calf.repsShown)
        assertEquals("27/leg, last set to failure", calf.repsShown(bodyweight = false, target = 27))
        assertEquals(12, crunch.reps); assertEquals(10, legRaise.reps)
        assertTrue(crunch.exercise.usesWeight && !legRaise.exercise.usesWeight)
        for (k in listOf(StrengthKind.PHASE1, StrengthKind.PHASE2, StrengthKind.PHASE3)) {
            val s = strengthSession(k)!!
            assertEquals(1, s.items.count { it.exercise.calf })
            val abSets = if (k == StrengthKind.PHASE1) 3 else ABS_SETS
            assertTrue(s.items.filter { it.exercise.calf }.all { it.sets == 3 && it.toFailure })
            assertTrue(k.name, s.items.filter { it.exercise.id in setOf("crunch_weighted", "roman_chair_leg_raise") }
                .all { it.sets == abSets && it.toFailure })
        }
        // Light days: 1 easy set for legs and pull; abs as usual (twice a week throughout).
        assertTrue(strengthSession(StrengthKind.LIGHT)!!.items.filter { it.toFailure }.map { it.exercise.id }
            .containsAll(listOf("crunch_weighted", "roman_chair_leg_raise")))
        assertEquals(1, strengthSession(StrengthKind.LIGHT)!!.items.first { it.exercise.calf }.sets)
        for (id in listOf("curl_up", "russian_twist", "calf_raise_slow", "calf_raise_seated", "side_abduction", "ab_rollout"))
            assertTrue(id, Exercises.byId(id)!!.retired)   // logged sets still resolve
        // Dumbbells, then bodyweight, then the machine; the pull-up is always last (user request, Nov 2026).
        assertEquals(listOf("split_squat", "calf_raise_straight", "single_leg_rdl", "dumbbell_row",
            "crunch_weighted", "roman_chair_leg_raise", "assisted_pull_up"), p1.items.map { it.exercise.id })
        assertEquals(listOf("crunch_weighted", "roman_chair_leg_raise"),
            strengthSession(StrengthKind.ABS)!!.items.map { it.exercise.id })
        assertTrue(strengthSession(StrengthKind.ABS)!!.items.filter { it.exercise.id != "prone_y_raise" && it.exercise.id != "chin_nod" }
            .all { it.sets == ABS_SETS && it.toFailure })
        for (k in StrengthKind.entries) strengthSession(k)?.let { s ->
            assertTrue(s.items.none { it.exercise.retired })
            if (k != StrengthKind.ABS) assertEquals("assisted_pull_up", s.items.last().exercise.id)
            val groups = s.items.map { if (it.exercise.inverted) 2 else if (it.exercise.usesWeight) 0 else 1 }
            assertEquals(groups.sorted(), groups)
        }
        assertEquals(listOf("crunch_weighted", "roman_chair_leg_raise", "assisted_pull_up"),
            strengthSession(StrengthKind.PHASE2)!!.items.map { it.exercise.id }.takeLast(3))
        // Before Dec 21 2026 the session had the pogo hops and the prone Y raise; those days keep them.
        assertEquals(listOf("pogo_hops", "roman_chair_leg_raise", "prone_y_raise", "chin_nod", "assisted_pull_up"),
            strengthSession(StrengthKind.PHASE2, SessionOptions(plyometrics = true, posture = true))!!.items.map { it.exercise.id }.takeLast(5))
        val row = p1.items.first { it.exercise.id == "dumbbell_row" }
        assertEquals(p1.items.first { it.exercise.id == "assisted_pull_up" }.sets, row.sets)
        assertEquals("8–10/arm", row.repsShown)
        assertNull(loadAdviceFor(crunch, mon, emptyMap()))
        for (k in StrengthKind.entries) strengthSession(k)?.let { s -> assertTrue(s.items.none { it.exercise.id == "hip_thrust_db" }) }
        assertTrue(Exercises.byId("hip_thrust_db")!!.retired)   // logged sets still resolve
        val p2 = strengthSession(StrengthKind.PHASE2)!!
        assertEquals(6, p2.items.first { it.exercise.id == "single_leg_rdl" }.reps)
        assertTrue(p2.items.none { it.exercise.id == "pogo_hops" })
        assertTrue(strengthSession(StrengthKind.PHASE2, SessionOptions(plyometrics = true))!!.items.any { it.exercise.id == "pogo_hops" })
        assertTrue(strengthSession(StrengthKind.PHASE1, SessionOptions(skipCalfRaises = true))!!.items.none { it.exercise.calf })
        assertTrue(strengthSession(StrengthKind.LIGHT)!!.items.none { it.exercise.id == "pogo_hops" })
    }

    @Test fun noPogoHopsOrPostureMovesFromDec21() {
        // Your request, Dec 21 2026. Days before keep what they were planned with, so logged sessions still match.
        val calf = CalfStatus()
        fun ids(kind: StrengthKind, date: LocalDate) = strengthSession(kind, InjuryMode.sessionOptions(calf, false, date))!!.items.map { it.exercise.id }
        assertTrue(ids(StrengthKind.PHASE2, LocalDate.of(2026, 12, 17)).containsAll(listOf("pogo_hops", "prone_y_raise", "chin_nod")))
        val gone = setOf("pogo_hops", "prone_y_raise", "chin_nod")
        for (k in listOf(StrengthKind.PHASE2, StrengthKind.PHASE3, StrengthKind.ABS, StrengthKind.LIGHT))
            for (d in listOf(LocalDate.of(2026, 12, 21), LocalDate.of(2027, 2, 8)))
                assertTrue("$k $d", ids(k, d).none { it in gone })
        // The calf guidance has no hops either; both posture moves still resolve for logged history.
        assertTrue(CalfStage.entries.flatMap { it.exercises }.none { it.exercise.id == "pogo_hops" })
        for (ex in listOf(Exercises.proneYRaise, Exercises.chinNod)) {
            assertEquals(ex, Exercises.byId(ex.id))
            assertTrue(Exercises.formerRoutine.contains(ex))
        }
        val abs = strengthSession(StrengthKind.ABS, InjuryMode.sessionOptions(calf, false, LocalDate.of(2026, 12, 22)))!!
        assertTrue(abs.notes.none { "posture" in it || "chin" in it })
        val p2 = strengthSession(StrengthKind.PHASE2, InjuryMode.sessionOptions(calf, false, LocalDate.of(2026, 12, 21)))!!
        assertTrue(p2.notes.none { "posture" in it || "pogo" in it })
    }

    @Test fun shorterRestsWhenMovingToTheNextExercise() {
        // Your request, Dec 21 2026: 60 s when the next set is a different exercise, 90 s before the same one again.
        for (k in listOf(StrengthKind.PHASE2, StrengthKind.PHASE3, StrengthKind.ABS)) {
            val s = strengthSession(k)!!
            assertEquals(k.name, 90, s.restSec); assertEquals(k.name, 60, s.switchRestSec)
            assertEquals(REST_TEXT, s.rest)
        }
        // Sessions without a split keep one rest for both.
        val light = strengthSession(StrengthKind.LIGHT)!!
        assertEquals(light.restSec, light.switchRestSec)
    }

    @Test fun postureMovesTwiceAWeekAndThreePullUpSets() {
        // Your request, Dec 18 2026: the shortest posture series, on every day the abs are trained (twice a week),
        // from Phase 2 on. The learning week and Phase 1 were already over and stay as they were.
        val past = setOf(StrengthKind.LEARN, StrengthKind.PHASE1)
        var checked = 0
        for (w in 1..30) {
            val week = Plan.weekDays(w)
            if (week.none { it.strength.isPlanned } || week.any { it.strength in past }) continue
            assertEquals("week $w", 2, week.count { d -> strengthSession(d.strength, SessionOptions(posture = true))?.items?.any { it.exercise.id == "chin_nod" } == true })
            checked++
        }
        assertTrue(checked >= 15)
        for (k in StrengthKind.entries) strengthSession(k)?.let { s ->
            val ids = s.items.map { it.exercise.id }
            if (k in past) { assertTrue(k.name, "chin_nod" !in ids && "prone_y_raise" !in ids); return@let }
            assertTrue(k.name, "prone_y_raise" !in ids && "chin_nod" !in ids)   // dropped from Dec 21 2026
            val before = strengthSession(k, SessionOptions(posture = true))!!
            val y = before.items.first { it.exercise.id == "prone_y_raise" }
            val nod = before.items.first { it.exercise.id == "chin_nod" }
            assertEquals(2, y.sets); assertEquals(12, y.reps)
            assertEquals(1, nod.sets); assertEquals("10 × 10-s holds", nod.repsShown)
            // Headers read "10 × 10-s holds" (not "1 × 10 × 10-s holds") and "2 × 12".
            assertEquals("10 × 10-s holds", nod.doseShown()); assertEquals("2 × 12", y.doseShown())
            assertTrue(y.exercise.controlWork && nod.exercise.controlWork)
            assertTrue(!y.toFailure && !nod.toFailure)
            // The pull-up machine stays last.
            if (k != StrengthKind.ABS) assertEquals("assisted_pull_up", ids.last())
        }
        // Both are on the floor with nothing on the feet, so injury mode keeps them.
        assertTrue(strengthSession(StrengthKind.PHASE2, InjuryMode.sessionOptions(CalfStatus(), injured = true, date = LocalDate.of(2026, 12, 17)))!!
            .items.any { it.exercise.id == "chin_nod" })
        // Pull-ups (or rows): 3 sets in Phase 2, so 6 sets a week (Ralston 2017's medium band). Phase 1 kept its 2.
        val p2 = strengthSession(StrengthKind.PHASE2)!!
        assertEquals(3, p2.items.first { it.exercise.id == "assisted_pull_up" }.sets)
        assertEquals(3, p2.items.first { it.exercise.id == "dumbbell_row" }.sets)
        assertEquals(2, strengthSession(StrengthKind.PHASE1)!!.items.first { it.exercise.id == "assisted_pull_up" }.sets)
    }

    @Test fun easierThanTargetAddsOneDumbbellStep() {
        val a = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10), rir = 4, perSide = true)))!!
        assertEquals(LoadChange.UP, a.change)
        assertEquals(45.0, a.weight, 0.0)
    }

    @Test fun muchEasierThanTargetTakesBiggerJump() {
        val a = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10), rir = 6)))!!
        assertEquals(LoadChange.BIG_UP, a.change)
        assertEquals(50.0, a.weight, 0.0)
        val small = loadAdvice(curl, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "curl_up", 20.0, listOf(12, 12), rir = 6)))!!
        assertEquals(25.0, small.weight, 0.0)
    }

    @Test fun fastCalfRaiseProgressesByRepsNotWeight() {
        // Heavy dumbbells gave out the user's grip first (Nov 2026): no load suggestion, even after 90 lb × 12.
        assertNull(loadAdvice(calf, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "calf_raise_straight", 90.0, listOf(12, 12), rir = 5))))
        assertNull(loadAdvice(calf, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "calf_raise_straight", 40.0, listOf(30, 30), rir = 4))))
    }

    @Test fun repsFarFromTargetGetANewWeightNotAMissedSet() {
        // A different rep target (old 2 × 6 logged, today 12): convert through the estimated max.
        val a = loadAdvice(curl, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "curl_up", 40.0, listOf(6, 6), rir = 2)))!!
        assertEquals(LoadChange.NEW_TARGET, a.change)
        assertTrue(a.weight < 40.0)
        assertTrue(a.reason.contains("New target"))
    }

    // ---- Failure-set system (your request, Nov 28 2026) ----
    private val failDays = Plan.days.filter { it.date >= FAIL_SET_START && it.strength == StrengthKind.PHASE1 }
    private val wk1 = failDays.first()
    private val wk2 = failDays.first { it.week > wk1.week }
    private fun log(day: PlannedDay, vararg ex: ExerciseLog) = day.index to DayLog(day.index, DayStatus.DONE, null, ex.toList(), xp = 10)
    private fun rxOn(day: PlannedDay, id: String) = strengthSession(day.strength)!!.items.first { it.exercise.id == id }

    @Test fun absTwiceAWeekThroughout() {
        // Every week from the first build week to the last light week has two sessions with the abs (your request).
        val first = Plan.days.first { it.strength == StrengthKind.PHASE1 }.week
        for (w in first..26) {
            val week = Plan.weekDays(w)
            assertEquals("week $w", 2, week.count { d -> strengthSession(d.strength)?.items?.any { it.exercise.id == "crunch_weighted" } == true })
        }
        val absDays = Plan.days.filter { it.strength == StrengthKind.ABS }
        assertEquals((17..26).toList(), absDays.map { it.week })
        for (d in absDays) {
            assertTrue(d.run.isEasyType)
            assertEquals(RunKind.REST, Plan.days[d.index + 1].run)   // a rest day after the failure sets
            val lift = Plan.weekDays(d.week).single { it.strength.isLift }
            assertTrue(kotlin.math.abs(d.index - lift.index) >= 3)
        }
        assertTrue(Plan.weekDays(27).none { it.strength.isPlanned })   // race week: nothing
        // The abs day counts as done with both ab exercises logged, and doesn't count toward lift badges.
        val d = absDays.first()
        val sets = listOf(SetLog(15.0, 12), SetLog(15.0, 12), SetLog(15.0, 15))
        val log = DayLog(d.index, DayStatus.DONE, RunLog(d.miles), listOf(ExerciseLog("crunch_weighted", sets), ExerciseLog("roman_chair_leg_raise", sets)))
        assertEquals(DayStatus.DONE, completionStatus(d, log.run, log.strength))
    }

    @Test fun failSetRepsBecomeNextWeeksTarget() {
        val logs = mapOf(log(wk1, ExerciseLog("calf_raise_straight", listOf(SetLog(40.0, 20), SetLog(40.0, 20), SetLog(40.0, 27)), perSide = true)))
        val t = failSetTarget(rxOn(wk2, "calf_raise_straight"), wk2, logs)!!
        assertEquals(27, t.reps); assertEquals(40.0, t.weight!!, 0.0)
        // Same week as the failure set: the target doesn't change mid-week.
        val sameWeek = failDays.firstOrNull { it.week == wk1.week && it.index > wk1.index }
        if (sameWeek != null) assertEquals(20, failSetTarget(rxOn(sameWeek, "calf_raise_straight"), sameWeek, logs)!!.reps)
        // A worse failure set lowers the target.
        val low = mapOf(log(wk1, ExerciseLog("calf_raise_straight", listOf(SetLog(40.0, 20), SetLog(40.0, 18), SetLog(40.0, 15)), perSide = true)))
        assertEquals(15, failSetTarget(rxOn(wk2, "calf_raise_straight"), wk2, low)!!.reps)
        // Bodyweight leg raises: reps only.
        val lr = mapOf(log(wk1, ExerciseLog("roman_chair_leg_raise", listOf(SetLog(0.0, 10), SetLog(0.0, 10), SetLog(0.0, 13)))))
        val l = failSetTarget(rxOn(wk2, "roman_chair_leg_raise"), wk2, lr)!!
        assertEquals(13, l.reps); assertNull(l.weight)
        // No load suggestion competes with the failure-set target.
        assertNull(loadAdviceFor(rxOn(wk2, "calf_raise_straight"), wk2, logs))
    }

    @Test fun crunchAddsWeightWhenTheFailureSetReaches20() {
        val logs = mapOf(log(wk1, ExerciseLog("crunch_weighted", listOf(SetLog(15.0, 12), SetLog(15.0, 12), SetLog(15.0, 21)))))
        val t = failSetTarget(rxOn(wk2, "crunch_weighted"), wk2, logs)!!
        assertEquals(12, t.reps); assertEquals(20.0, t.weight!!, 0.0)
        val under = mapOf(log(wk1, ExerciseLog("crunch_weighted", listOf(SetLog(15.0, 12), SetLog(15.0, 12), SetLog(15.0, 17)))))
        assertEquals(17, failSetTarget(rxOn(wk2, "crunch_weighted"), wk2, under)!!.reps)
    }

    @Test fun calfLogsFromBeforeTheSwitchDontSetTheTarget() {
        val before = Plan.days.last { it.date < FAIL_SET_START && it.strength == StrengthKind.PHASE1 }
        val logs = mapOf(log(before, ExerciseLog("calf_raise_straight", listOf(SetLog(90.0, 12), SetLog(90.0, 12)), perSide = true)))
        val t = failSetTarget(rxOn(wk1, "calf_raise_straight"), wk1, logs)!!
        assertEquals(20, t.reps); assertNull(t.weight)
        assertNull(failSetTarget(strengthSession(StrengthKind.LIGHT)!!.items.first { it.exercise.calf }, wk1, logs))
    }

    @Test fun failureSetFeedbackNamesNextWeeksTarget() {
        val tips = strengthFeedback(calf, ExerciseLog("calf_raise_straight", listOf(SetLog(40.0, 20), SetLog(40.0, 20), SetLog(40.0, 26)), perSide = true),
            null, StrengthKind.PHASE1)
        assertEquals(TipLevel.GREAT, tips.single().level)
        assertTrue(tips.single().text.contains("26"))
    }

    @Test fun onTargetHoldsAndMissedRepsBacksOff() {
        val same = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10), rir = 3)))!!
        assertEquals(LoadChange.SAME, same.change)
        assertEquals(40.0, same.weight, 0.0)
        val down = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(8, 6), rir = 0)))!!
        assertEquals(LoadChange.DOWN, down.change)
        assertEquals(35.0, down.weight, 0.0)
    }

    @Test fun twoForTwoWithoutRir() {
        val once = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10))))!!
        assertEquals(LoadChange.SAME, once.change)
        val twice = loadAdvice(squat, StrengthKind.PHASE1, nextMon.date,
            listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10)), entry(thu, "split_squat", 40.0, listOf(10, 10, 10))))!!
        assertEquals(LoadChange.UP, twice.change)
    }

    @Test fun olderFeelLogsStillWork() {
        val a = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10), feel = Feel.EASY)))!!
        assertEquals(LoadChange.BIG_UP, a.change)
    }

    @Test fun assistedPullUpProgressesByRemovingCounterweight() {
        val a = loadAdvice(pull, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "assisted_pull_up", 60.0, listOf(8, 8), rir = 4)))!!
        assertEquals(55.0, a.weight, 0.0)
        val hard = loadAdvice(pull, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "assisted_pull_up", 60.0, listOf(6, 5), rir = 0)))!!
        assertTrue(hard.weight > 60.0)
    }

    @Test fun phaseChangeUsesEstimatedMaxAndStartsLight() {
        val lastP1 = day(2026, 12, 10)
        val firstP2 = day(2026, 12, 14)
        val rx = strengthSession(StrengthKind.PHASE2)!!.items.first { it.exercise.id == "split_squat" }
        val a = loadAdvice(rx, StrengthKind.PHASE2, firstP2.date, listOf(entry(lastP1, "split_squat", 40.0, listOf(10, 10, 10), rir = 3)))!!
        assertEquals(LoadChange.NEW_TARGET, a.change)
        // e1RM = 40 × (1 + 13/30) = 57.3; 6 reps with 2 left = 57.3 / (1 + 8/30) = 45.3; ×0.9 first heavy week = 40.7 → 40.
        assertEquals(40.0, a.weight, 0.0)
    }

    @Test fun longBreakEasesBackIn() {
        val a = loadAdvice(squat, StrengthKind.PHASE1, LocalDate.of(2026, 11, 23),
            listOf(entry(mon, "split_squat", 40.0, listOf(10, 10, 10), rir = 3)))!!
        assertEquals(LoadChange.RETURNING, a.change)
        assertEquals(35.0, a.weight, 0.0)
    }

    @Test fun lightDayIsSixtyPercent() {
        val rx = strengthSession(StrengthKind.LIGHT)!!.items.first { it.exercise.id == "split_squat" }
        val p3 = day(2027, 2, 22)
        val a = loadAdvice(rx, StrengthKind.LIGHT, LocalDate.of(2027, 3, 1), listOf(entry(p3, "split_squat", 50.0, listOf(5, 5), rir = 2)))!!
        assertEquals(30.0, a.weight, 0.0)
    }

    @Test fun perSetWeightsUseWorkingSets() {
        val ramp = ExerciseHistoryEntry(mon.index, mon.strength,
            ExerciseLog("split_squat", listOf(SetLog(30.0, 10), SetLog(40.0, 10)), rir = 4))
        assertEquals(45.0, loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(ramp))!!.weight, 0.0)
        val backOff = ExerciseHistoryEntry(mon.index, mon.strength,
            ExerciseLog("split_squat", listOf(SetLog(40.0, 10), SetLog(30.0, 10)), rir = 4))
        val a = loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(backOff))!!
        assertEquals(LoadChange.SAME, a.change)
        assertEquals(40.0, a.weight, 0.0)
    }

    @Test fun bodyweightGetsNoLoadAdvice() {
        assertNull(loadAdvice(squat, StrengthKind.PHASE1, thu.date, listOf(entry(mon, "split_squat", 0.0, listOf(12, 12), rir = 3, bodyweight = true))))
        val hops = strengthSession(StrengthKind.PHASE2, SessionOptions(plyometrics = true))!!.items.first { it.exercise.id == "pogo_hops" }
        assertNull(loadAdvice(hops, StrengthKind.PHASE2, thu.date, listOf(entry(mon, "pogo_hops", 0.0, listOf(10, 10), rir = 3))))
        // A bodyweight set never triggers the "enter the weight" warning.
        val tips = strengthFeedback(squat, ExerciseLog("split_squat", listOf(SetLog(0.0, 10)), rir = 3, bodyweight = true), null, StrengthKind.PHASE1)
        assertTrue(tips.none { it.text.contains("Enter the weight") })
    }

    @Test fun retiredMachineHistoryStillResolves() {
        for (id in listOf("leg_press", "calf_raise", "hip_thrust", "hip_abduction", "leg_curl")) {
            val ex = Exercises.byId(id)
            assertTrue(id, ex != null && ex.retired)
        }
        assertTrue(Exercises.routine.none { it.retired })
    }

    @Test fun noHistoryNoAdvice() {
        assertNull(loadAdvice(squat, StrengthKind.PHASE1, thu.date, emptyList()))
    }
}

class CalfGuideTest {
    @Test fun asymmetryAndBenchmarks() {
        val t = CalfTest(10, soreReps = 27, otherReps = 30)
        assertEquals(0.1, CalfGuide.asymmetry(t)!!, 1e-9)
        assertFalse(CalfGuide.raisesPassed(t)) // sore side under 30
        assertTrue(CalfGuide.raisesPassed(CalfTest(10, soreReps = 31, otherReps = 33)))
        assertFalse(CalfGuide.raisesPassed(CalfTest(10, soreReps = 30, otherReps = 40))) // 25% weaker
        assertTrue(CalfGuide.hopsPassed(CalfTest(10, hops = 20, hopsSymptomFree = true)))
        assertFalse(CalfGuide.hopsPassed(CalfTest(10, hops = 20, hopsSymptomFree = false)))
    }

    @Test fun stagesGateRoutineAndStretches() {
        val early = CalfStatus(flagged = true, stage = 1)
        assertTrue(CalfGuide.skipRoutineCalfRaises(early))
        assertFalse(CalfGuide.plyometricsAllowed(early))
        assertFalse(early.currentStage.calfStretchesAllowed)
        val s3 = CalfStatus(flagged = true, stage = 3)
        assertFalse(CalfGuide.skipRoutineCalfRaises(s3))
        assertTrue(s3.currentStage.calfStretchesAllowed)
        assertTrue(CalfGuide.plyometricsAllowed(CalfStatus()))
        assertEquals(4, CalfStage.entries.size)
    }
}

class WorkoutStepsTest {
    private val settings = Settings()

    @Test fun everyPlanRunDayParses() {
        for (d in Plan.days.filter { it.run.isRun }) {
            val steps = WorkoutSteps.steps(d, settings)
            assertTrue("no steps for ${d.date}: ${d.text}", steps.isNotEmpty())
            assertTrue("unparsed ${d.date}: ${d.text}", steps.none { it.kind == StepKind.NOTE && it.title == "Workout" })
        }
    }

    @Test fun qualityWorkoutsHaveWarmupWorkAndCooldown() {
        for (d in Plan.days.filter { it.run in setOf(RunKind.TEMPO, RunKind.HILLS, RunKind.FARTLEK) }) {
            val kinds = WorkoutSteps.steps(d, settings).map { it.kind }
            assertTrue("${d.date}", StepKind.WARMUP in kinds && StepKind.WORK in kinds && StepKind.COOLDOWN in kinds)
        }
    }

    @Test fun specificWorkouts() {
        val tempo = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2026, 12, 23))!!, settings)
        assertEquals("Warm-up 1.5 mi", tempo[0].title)
        // Each repeat is its own step, so "2 × 10 min" reads as two 10-minute pieces.
        assertEquals(listOf("Warm-up 1.5 mi", "Tempo 1 of 2 · 10 min", "Easy jog 3 min", "Tempo 2 of 2 · 10 min", "Cool-down"),
            tempo.map { it.title })
        assertTrue(tempo[1].detail.contains("comfortably hard"))
        assertTrue(tempo[4].detail.contains("5 mi total"))
        val miles = WorkoutSteps.steps(Plan.days.first { "5 × 1 mi at tempo" in it.text }, settings)
        assertEquals(5, miles.count { it.kind == StepKind.WORK }); assertEquals(4, miles.count { it.kind == StepKind.RECOVERY })
        assertEquals("Tempo 5 of 5 · 1 mi", miles.last { it.kind == StepKind.WORK }.title)
        assertEquals("Easy jog 90 s", miles.first { it.kind == StepKind.RECOVERY }.title)
        val mp = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2027, 1, 27))!!, settings)
        assertEquals("4 mi at marathon pace", mp[1].title)
        assertTrue(mp[1].detail.contains("10:18"))
        assertEquals("Cool-down 1.5 mi", mp[2].title)
        val long = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2027, 3, 14))!!, settings)
        assertEquals("13 mi easy", long[0].title)
        assertEquals("Last 4 mi at marathon pace", long[1].title)
        val strides = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2026, 11, 25))!!, settings)
        assertEquals("Then 6 uphill strides, 15 s each", strides[1].title)
        val noSeconds = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2027, 4, 15))!!, settings)
        assertEquals("Then 4 strides, 15–20 s each", noSeconds[1].title)
        val fuel = WorkoutSteps.steps(Plan.dayOn(LocalDate.of(2027, 1, 10))!!, settings)
        assertTrue(fuel.any { it.kind == StepKind.NOTE && it.detail.startsWith("Start practicing fuel") })
    }

    @Test fun cappedLongRunUsesScheduledDistance() {
        // When the long-run rule shortens a run, the steps follow the scheduled distance.
        val day = Plan.dayOn(LocalDate.of(2027, 3, 14))!!
        val capped = day.copy(miles = 15.0, text = rewriteMiles(day.text, 15.0))
        val steps = WorkoutSteps.steps(capped, settings)
        assertEquals("11 mi easy", steps[0].title)
    }
}

class GameTest {
    @Test fun xpAndLevels() {
        val day = Plan.dayOn(LocalDate.of(2026, 10, 19))!! // 2 mi easy + strength
        val log = DayLog(day.index, DayStatus.DONE, RunLog(2.0),
            Exercises.routine.map { ExerciseLog(it.id, listOf(SetLog(50.0, 12))) })
        assertEquals(10 + 6 + 25, Game.xpFor(day, log))
        assertEquals(1, Game.level(0).level)
        assertEquals(2, Game.level(150).level)
        assertFalse(Game.level(150).progress > 1f)
    }

    @Test fun halfMarathonAt13Point1IsDone() {
        val half = Plan.dayOn(LocalDate.of(2027, 3, 7))!!
        assertEquals(DayStatus.DONE, completionStatus(half, RunLog(13.1, raceTimeSec = 7800), emptyList()))
        assertTrue(runFeedback(half, RunLog(13.1, raceTimeSec = 7800), Settings(), 14.5).none { it.text.contains("short") })
    }

    @Test fun perfectDaysFullWeeksComebacksAndPrs() {
        val today = LocalDate.of(2026, 11, 2)
        val week1 = Plan.weekDays(1).filter { it.isTrainingDay }
        val week2 = Plan.weekDays(2).filter { it.isTrainingDay }
        val logs = mutableMapOf<Int, DayLog>()
        // Week 1 all done, with lifts that get stronger.
        week1.forEachIndexed { i, d ->
            logs[d.index] = DayLog(d.index, DayStatus.DONE, RunLog(d.miles),
                if (d.strength.isPlanned) Exercises.routine.map { ExerciseLog(it.id, listOf(SetLog(100.0 + i * 10, 12)), rir = 3) } else emptyList())
        }
        // Week 2: three misses, then a comeback on Sunday.
        week2.dropLast(1).forEach { logs[it.index] = DayLog(it.index, DayStatus.MISSED, missReason = MissReason.BUSY) }
        week2.last().let { logs[it.index] = DayLog(it.index, DayStatus.DONE, RunLog(it.miles)) }
        val stretch = week1.map { it.index }.toSet()
        val p = computeProgress(Schedule(logs, Settings(), today), logs, stretch, today)
        assertEquals(week1.size, p.perfectDays)
        assertEquals(1, p.fullWeeks)
        assertTrue("comeback" in p.badges)
        assertTrue("pr" in p.badges)
        assertTrue("week_complete" in p.badges)
    }

    @Test fun newBadges() {
        val today = LocalDate.of(2027, 1, 25)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            it.index to DayLog(it.index, DayStatus.DONE, run = if (it.run.isRun) RunLog(it.miles, segmentPaceSec = 618) else null, xp = 40)
        }
        val p = computeProgress(Schedule(logs, Settings(), today), logs, emptySet(), today)
        for (b in listOf("miles_26", "turkey", "jingle", "new_year", "halfway", "weeks_4", "streak_50", "level_5", "sunday_10"))
            assertTrue("$b missing: ${p.badges}", b in p.badges)
        assertTrue("bib_ready" !in p.badges)
        // By mid-March there have been 6 marathon-pace runs, all logged on goal pace.
        val feb = LocalDate.of(2027, 3, 15)
        val logs2 = Plan.days.filter { it.date < feb && it.isTrainingDay }.associate {
            it.index to DayLog(it.index, DayStatus.DONE, run = if (it.run.isRun) RunLog(it.miles, segmentPaceSec = 625) else null)
        }
        assertTrue("mp_5" in computeProgress(Schedule(logs2, Settings(), feb), logs2, emptySet(), feb).badges)
        assertEquals(Game.badges.size, Game.badges.map { it.id }.toSet().size) // ids are unique
        assertTrue(p.badgeProgress.keys.all { id -> Game.badges.any { it.id == id } })
    }

    @Test fun streakShieldedBySickness() {
        val today = LocalDate.of(2026, 10, 26)
        val logs = Plan.days.filter { it.date < today && it.isTrainingDay }.associate {
            val status = if (it.date == LocalDate.of(2026, 10, 21)) DayStatus.MISSED else DayStatus.DONE
            it.index to DayLog(it.index, status, run = if (status == DayStatus.DONE && it.run.isRun) RunLog(it.miles) else null,
                missReason = if (status == DayStatus.MISSED) MissReason.SICK_SYSTEMIC else null, xp = 10)
        }
        val p = computeProgress(Schedule(logs, Settings(), today), logs, emptySet(), today)
        assertEquals(logs.values.count { it.status == DayStatus.DONE }, p.streak)
        assertTrue("first_step" in p.badges)
    }
}

class StretchRoutineTest {
    @Test fun fullRoutineAfterRuns() {
        val segs = StretchRoutine.segments(calfAllowed = true, beforeRun = false)
        assertEquals(6, segs.size)
        assertEquals(listOf(90, 90, 60, 60, 60, 60), segs.map { it.seconds })
        assertEquals(420, StretchRoutine.totalSeconds(segs))
        assertEquals(listOf(90, 180, 240, 300, 360), StretchRoutine.boundaries(segs))
    }

    @Test fun beforeRunHoldsStayUnder60Seconds() {
        val segs = StretchRoutine.segments(calfAllowed = true, beforeRun = true)
        assertTrue(segs.all { it.seconds < 60 })
    }

    @Test fun calfStretchesPausedInEarlyStages() {
        assertFalse(StretchRoutine.calfStretchesAllowed(CalfStatus(flagged = true, stage = 1)))
        assertFalse(StretchRoutine.calfStretchesAllowed(CalfStatus(flagged = true, stage = 2)))
        assertTrue(StretchRoutine.calfStretchesAllowed(CalfStatus(flagged = true, stage = 3)))
        assertTrue(StretchRoutine.calfStretchesAllowed(CalfStatus()))
        val segs = StretchRoutine.segments(calfAllowed = false, beforeRun = false)
        assertEquals(listOf("quad_stretch", "quad_stretch"), segs.map { it.exercise.id })
    }

    @Test fun positionInRoutine() {
        val segs = StretchRoutine.segments(calfAllowed = true, beforeRun = false)
        assertEquals(0 to 90, StretchRoutine.at(segs, 0))
        assertEquals(1 to 1, StretchRoutine.at(segs, 179))
        assertEquals(2 to 60, StretchRoutine.at(segs, 180))
        assertNull(StretchRoutine.at(segs, 420))
    }
}

class EasyZoneTest {
    @Test fun effortFirstThenPace() {
        assertTrue(easyRunInZone(RunLog(4.0, paceSec = 630, effort = 3), null))          // 10:30 but easy effort
        assertFalse(easyRunInZone(RunLog(4.0, paceSec = 720, effort = 6), null))         // slow but hard
        assertFalse(easyRunInZone(RunLog(4.0, paceSec = 630, effort = 3, avgHr = 160), 150)) // HR over cap
        assertTrue(easyRunInZone(RunLog(4.0, paceSec = 720), null))                       // no effort: pace decides
        assertFalse(easyRunInZone(RunLog(4.0, paceSec = 600), null))
    }

    @Test fun calfXpAndBadges() {
        val today = LocalDate.of(2026, 11, 2)
        val calfDays = Plan.days.filter { it.date < today }.take(10).map { it.index }.toSet()
        val base = computeProgress(Schedule(emptyMap(), Settings(), today), emptyMap(), emptySet(), today)
        val p = computeProgress(Schedule(emptyMap(), Settings(), today), emptyMap(), emptySet(), today,
            calfDays = calfDays, calfTests = listOf(CalfTest(0, soreReps = 30, otherReps = 32)))
        assertEquals(base.xp + 10 * Game.CALF_XP, p.xp)
        assertTrue("calf_10" in p.badges)
        assertTrue("calf_cleared" in p.badges)
    }
}

class BodyweightVersionTest {
    @Test fun perSideFollowsTheVersionDone() {
        assertFalse(Exercises.hipThrust.perSideFor(false))
        assertTrue(Exercises.hipThrust.perSideFor(true))          // single-leg hip thrust
        assertTrue(Exercises.singleLegRdl.perSideFor(false))
        assertFalse(Exercises.singleLegRdl.perSideFor(true))      // sliding leg curl uses both legs
        assertTrue(Exercises.splitSquat.perSideFor(true))
        assertEquals("Sliding leg curl (bodyweight)", Exercises.singleLegRdl.nameFor(true))
        val rx = strengthSession(StrengthKind.PHASE1)!!.items.first { it.exercise.id == "single_leg_rdl" }
        assertEquals("8–10/leg", rx.repsShown)
        assertEquals("8–10", rx.repsShown(bodyweight = true))
    }
}

class RecentEasyPaceTest {
    @Test fun averagesTheLastEasyRuns() {
        val easy = Plan.days.filter { it.run == RunKind.EASY }.take(6)
        val logs = easy.mapIndexed { i, d -> d.index to DayLog(d.index, DayStatus.DONE, RunLog(d.miles, paceSec = 620 + i * 2)) }.toMap()
        assertNull(recentEasyPace(logs, easy[2].index))                   // only 2 before it
        assertEquals((622 + 624 + 626 + 628 + 630) / 5, recentEasyPace(logs, easy.last().index + 1))
    }
}

class NutritionTest {
    private val p = NutritionProfile(enabled = true)   // 184 lb, 6'0", 33, male, 21% body fat
    private val restDay = Plan.days.first { !it.isTrainingDay && it.date >= LocalDate.of(2026, 11, 16) }
    private val easy4 = Plan.days.first { it.run == RunKind.EASY && it.miles == 4.0 }

    @Test fun restingEnergyIsMifflinStJeor() {
        // 10 × 83.46 kg + 6.25 × 182.88 cm − 5 × 33 + 5
        assertEquals(1817.6, Nutrition.restingKcal(p), 1.0)
        assertEquals(117.0, Nutrition.runKcal(p, 1.0), 1.0)
        assertEquals(165, Nutrition.proteinTarget(p))
    }

    @Test fun targetsFollowMileageAndPauseInTheTaper() {
        val rest = Nutrition.target(p, restDay)
        assertTrue(rest.deficit)
        assertEquals((1817.6 * 1.4 * 0.82).toInt().toDouble(), rest.kcal.toDouble(), 3.0)
        val run = Nutrition.target(p, easy4)
        assertEquals(rest.kcal + (4 * 117 * 0.82), run.kcal.toDouble(), 6.0)
        assertTrue(run.fuelServings > rest.fuelServings)
        val race = Plan.days.last()
        assertFalse(Nutrition.target(p, race).deficit)
        val taper = Plan.days.first { it.phase == Phase.TAPER }
        assertFalse(Nutrition.target(p, taper).deficit)
        assertFalse(Nutrition.target(p, Plan.dayOn(LocalDate.of(2027, 3, 7))!!).deficit)
        // Energy availability: (eaten − running) ÷ lean mass.
        assertEquals((run.kcal - 4 * 117) / (83.46 * 0.79), run.energyAvailability, 0.3)
    }

    @Test fun defaultMenusHitProteinAndSitNearTheRestDayTarget() {
        for (week in 0..1) for (dow in java.time.DayOfWeek.entries) {
            val menu = MealPrep.menu(week, null)
            val m = MealSlot.entries.map { menu.meal(it, dow).macros }.reduce { a, b -> a + b }
            assertTrue("protein ${m.protein}", m.protein >= 165)
            // Light breakfast + two ~650 kcal meals (the plain chicken is counted at its raw weight since Dec 10).
            assertTrue("kcal ${m.kcal}", m.kcal in 1600.0..2100.0)
            assertTrue("fat share", m.fat * 9 / m.kcal >= 0.15)
        }
        assertTrue(Nutrition.fuelOptions.all { it.macros.kcal in 215.0..275.0 })
    }

    @Test fun everyDeckRecipeMakesAMealNearTheTargets() {
        assertEquals(56, MealPrep.deck.size)
        for (r in MealPrep.deck) {
            val m = MealPrep.portion(r).macros
            // Ground-beef dishes run highest: the beef that tops up their protein also brings fat.
            assertTrue("${r.title}: ${m.kcal} kcal", m.kcal in 480.0..900.0)
            assertTrue("${r.title}: ${m.protein} g protein", m.protein in 54.0..85.0)
        }
        // Across the deck the meals average the protein target, so any two picks land near 165 g a day with breakfast.
        assertTrue(MealPrep.deck.map { MealPrep.portion(it).macros.protein }.average() >= MealPrep.MEAL_PROTEIN)
        // A recipe rich in protein gets no top-up; the stir-fry keeps its cup of rice.
        assertEquals(0.0, MealPrep.portion(allRecipes.getValue("chicken-pepper-bake")).topUpUnits, 0.0)
        assertEquals(158, MealPrep.portion(allRecipes.getValue("chicken-cabbage-stir-fry")).riceGrams)
        assertEquals("2 cups (506 g)", MealPrep.portion(allRecipes.getValue("chicken-pepper-bake")).amount)
        assertTrue(MealPrep.portion(allRecipes.getValue("chicken-and-black-bean-salsa-burritos")).amount.startsWith("1 burrito"))
        // Two-part servings are counted as servings: "2 servings (each 1 cup chicken curry, ⅓ cup rice)".
        assertEquals("2 servings (each 1 cup chicken curry, ⅓ cup rice)", MealPrep.portion(allRecipes.getValue("thai-chicken-curry")).amount)
    }

    @Test fun proteinTopUpsAreAlwaysMoreOfTheRecipesOwnMeat() {
        var topped = 0
        for (r in MealPrep.deck) {
            val po = MealPrep.portion(r)
            if (po.topUpUnits == 0.0) continue
            topped++
            val meat = r.ingredients.first { it.dept == Dept.MEAT }
            assertEquals(r.title, meat.item, po.topUp!!.item)
            // Never chicken for a beef or turkey dish (or the other way round).
            val chickenDish = meat.item.contains("hicken")
            assertEquals(r.title, chickenDish, po.topUp.foodId.startsWith("chicken"))
            assertTrue(r.title, po.description.contains("more ${po.topUp.name}"))
        }
        assertTrue(topped > 20)
        // Beef dishes get more beef; turkey dishes more turkey; cooked-chicken dishes more cooked chicken (in cups).
        val beef = MealPrep.portion(allRecipes.getValue("cheesy-beef-pasta"))
        assertEquals("beef_raw", beef.topUp!!.foodId)
        assertTrue(beef.description, beef.description.endsWith("oz more ground beef (raw weight)"))
        assertEquals("turkey_raw", MealPrep.portion(allRecipes.getValue("turkey-pumpkin-chili")).topUp!!.foodId)
        val cooked = MealPrep.portion(allRecipes.getValue("sesame-noodles-broccoli-and-chicken"))
        assertEquals("cup chopped", cooked.topUp!!.unit)
        assertEquals(cooked.topUpUnits * MealPrep.COOKED_CHICKEN_CUP_G, cooked.topUpGrams.toDouble(), 0.5)
        // Meats the app doesn't top up (stew meat, a roast, a whole chicken) don't need it.
        for (id in listOf("beef-stew", "slow-cooker-roast", "chicken-mole-mole-de-pollo")) {
            assertNull(id, MealPrep.portion(allRecipes.getValue(id)).topUp)
            assertTrue(id, MealPrep.portion(allRecipes.getValue(id)).macros.protein >= 54)
        }
    }

    @Test fun newRecipesJoinTheDeckAFewAWeek() {
        val ss = allRecipes.values.filter { it.source == RecipeSource.SPEND_SMART }
        assertEquals(21, ss.size)
        assertTrue(allRecipes.values.filter { it.source == RecipeSource.FOOD_HERO }.all { it.deckWeek == 0 })
        assertTrue(ss.all { it.deckWeek in 10..19 })
        for (w in 0..30) assertTrue("week $w", MealPrep.newIn(w).size <= MealPrep.NEW_PER_WEEK_MAX)
        assertEquals(35, MealPrep.deck(9).size)
        assertEquals(3, MealPrep.newIn(10).size)
        assertEquals(38, MealPrep.deck(10).size)
        assertEquals(MealPrep.deck.size, MealPrep.deck(19).size)
        // Every week from 10 to 19 brings something new; the default menus are on the deck from the start.
        assertTrue((10..19).all { MealPrep.newIn(it).isNotEmpty() })
        for (w in 0..1) assertTrue(MealPrep.defaultPicks(w).all { pk -> MealPrep.deck(0).any { it.id == pk.recipeId } })
        // No two recipes with the same title.
        assertEquals(allRecipes.size, allRecipes.values.map { it.title.lowercase() }.toSet().size)
    }

    @Test fun recipesAreAsPublished() {
        assertEquals(57, allRecipes.size)   // 56 lunch/dinner recipes + the breakfast quiche muffins
        for (r in allRecipes.values) {
            val prefix = if (r.source == RecipeSource.FOOD_HERO) "https://foodhero.org/recipes/" else "https://spendsmart.extension.iastate.edu/recipe/"
            assertTrue(r.url, r.url.startsWith(prefix))
            assertTrue(r.ingredients.isNotEmpty() && r.steps.isNotEmpty())
            // Label energy roughly matches its own macros (4/4/9 kcal per g), so a transcription slip would show.
            val m = r.perServing
            assertEquals(r.title, m.kcal, 4 * m.protein + 4 * m.carbs + 9 * m.fat, 0.15 * m.kcal + 10)
            assertFalse(r.title, r.style == "Breakfast" && r in MealPrep.deck)
        }
        // As published: the stir-fry starts with 3 chicken breast halves; section headings are kept.
        assertEquals("3 chicken breast halves, cut into strips", allRecipes.getValue("chicken-cabbage-stir-fry").ingredients.first().line)
        assertTrue(allRecipes.getValue("cheesy-polenta-pie").ingredients.first().isHeading)
        assertEquals("1 1/2 pounds stew meat (beef chuck)", allRecipes.getValue("beef-stew").ingredients.first().line)
        // No breakfast, snack or dessert on the deck; three meals a day, and a light breakfast.
        assertEquals(3, MealSlot.entries.size)
        assertTrue(Nutrition.breakfast.macros.kcal < 500)
        assertEquals(setOf("Tex-Mex & Latin", "Asian-style", "Roasted & baked", "Pasta & comfort", "Soups"), MealPrep.styles.toSet())
    }

    @Test fun picksShareTheWeeksFourteenMeals() {
        var picks = MealPrep.add(emptyList(), "salsa-chicken")
        assertEquals(listOf(14), picks.map { it.meals })
        picks = MealPrep.add(picks, "beef-and-broccoli")
        assertEquals(listOf(7, 7), picks.map { it.meals })
        picks = MealPrep.add(picks, "quick-lasagna")
        assertEquals(listOf(5, 5, 4), picks.map { it.meals })
        assertEquals(picks, MealPrep.add(picks, "quick-lasagna"))            // already in
        picks = MealPrep.adjust(picks, "quick-lasagna", +1)                     // takes one from the biggest
        assertEquals(14, picks.sumOf { it.meals }); assertEquals(5, picks.last().meals)
        picks = MealPrep.add(MealPrep.add(picks, "salsa-chicken"), "chicken-creole")
        assertEquals(4, picks.size)
        assertEquals(picks, MealPrep.add(picks, "white-chicken-chili"))        // four is the limit
        picks = MealPrep.remove(picks, "salsa-chicken")
        assertEquals(listOf(5, 5, 4), picks.map { it.meals })
        // Lunch and dinner differ every day with two recipes, and each covers its share.
        val menu = MealPrep.menu(10, MealPrep.add(MealPrep.add(emptyList(), "salsa-chicken"), "beef-and-broccoli"))
        assertTrue(menu.chosen)
        val days = java.time.DayOfWeek.entries
        assertTrue(days.all { menu.recipeFor(MealSlot.LUNCH, it) != menu.recipeFor(MealSlot.DINNER, it) })
        assertEquals(7, days.count { menu.recipeFor(MealSlot.LUNCH, it)?.id == "salsa-chicken" } +
            days.count { menu.recipeFor(MealSlot.DINNER, it)?.id == "salsa-chicken" })
        // Uneven splits still keep lunch and dinner apart when no recipe has more than 7 meals …
        for (split in listOf(listOf(7, 4, 3), listOf(6, 5, 3), listOf(7, 6, 1), listOf(5, 3, 3, 3), listOf(4, 4, 3, 3))) {
            val ids = listOf("salsa-chicken", "beef-and-broccoli", "quick-lasagna", "chicken-creole")
            val m = MealPrep.menu(10, split.mapIndexed { i, n -> PrepPick(ids[i], n) })
            assertTrue("$split", days.all { m.recipeFor(MealSlot.LUNCH, it) != m.recipeFor(MealSlot.DINNER, it) })
            split.forEachIndexed { i, n ->
                assertEquals(n, days.count { m.recipeFor(MealSlot.LUNCH, it)?.id == ids[i] } +
                    days.count { m.recipeFor(MealSlot.DINNER, it)?.id == ids[i] })
            }
        }
        // … and with 8 of 14 one day has to repeat (7 days, 8 meals).
        val eight = MealPrep.menu(10, listOf(PrepPick("salsa-chicken", 8), PrepPick("beef-and-broccoli", 6)))
        assertEquals(1, days.count { eight.recipeFor(MealSlot.LUNCH, it) == eight.recipeFor(MealSlot.DINNER, it) })
        // Nothing picked (or a recipe id that no longer exists): the week falls back to the default menu.
        assertFalse(MealPrep.menu(10, listOf(PrepPick("gone", 14))).chosen)
    }

    @Test fun shoppingListScalesTheRecipesForOneCookPerWeek() {
        val weekDays = Plan.weekDays(5)
        val menu = MealPrep.menu(5, null)
        val list = MealPrep.shoppingList(weekDays, menu, emptyMap())
        assertEquals(list.size, list.map { it.key }.toSet().size)
        assertEquals(list.map { it.dept.ordinal }.sorted(), list.map { it.dept.ordinal })
        // Every recipe batch covers its meals.
        for (b in menu.batches) {
            val per = b.portion?.servings ?: Nutrition.breakfast.recipeServings
            assertTrue(b.recipe.title, b.batches * b.recipe.servings >= b.meals * per)
        }
        assertEquals("2¼ lb", unitAmount(2.25, "lb"))
        assertEquals("1 cup", unitAmount(1.0, "cups"))
        assertEquals("2½ cans (15 oz)", unitAmount(2.5, "can (15 oz)"))
        assertEquals("3 cups chopped", unitAmount(3.0, "cup chopped"))
        assertEquals("2 breasts", unitAmount(2.0, "breast"))
        // One line per item, whole counts for things bought whole, and the recipes that need each item.
        assertEquals(list.size, list.map { it.label }.toSet().size)
        val onions = list.first { it.label == "Onions" }
        assertFalse(onions.amount, onions.amount.contains("½"))
        assertTrue(list.first { it.label == "Cornstarch" }.forRecipes.isNotEmpty())
        // Your edits carry into the list: drop the cornstarch, swap the chicken for thighs, add a lime.
        val r = allRecipes.getValue("chicken-cabbage-stir-fry")
        val cs = r.ingredients.indexOfFirst { it.item == "Cornstarch" }
        val edit = RecipeEdit(
            lines = mapOf(cs to IngredientEdit(1.0, "Tbsp", "Cornstarch", removed = true),
                0 to IngredientEdit(1.5, "lb", "Chicken thighs (boneless)")),
            added = listOf(RecipeIngredient("1 lime", 1.0, "", "Lime", Dept.PRODUCE)),
        )
        val edited = MealPrep.shoppingList(Plan.weekDays(5), MealPrep.menu(5, null), mapOf(r.id to edit))
        assertTrue(edited.any { it.label == "Lime" })
        assertTrue(edited.any { it.label == "Chicken thighs (boneless)" && it.amount.endsWith("lb") })
        assertTrue(edited.none { it.label == "Cornstarch" })   // the stir-fry was the week's only use
        assertTrue(r.cookLines(edit).first().edited)
        assertEquals("1½ lb Chicken thighs (boneless)", r.cookLines(edit).first().text)
    }

    @Test fun theSameIngredientAddsUpAcrossRecipes() {
        fun line(item: String, amount: Double, unit: String, dept: Dept = Dept.MEAT) = ShopMerge.Line(item, amount, unit, dept, "r")
        // Your example: 1 lb of chicken in one recipe and 1¼ lb of chicken breast in another → one line, 2¼ lb.
        val chicken = ShopMerge.merge(listOf(line("Chicken, boneless & skinless (breasts or thighs)", 1.0, "lb"), line(ShopMerge.CHICKEN, 1.25, "lb")))
        assertEquals(1, chicken.size)
        assertEquals(ShopMerge.CHICKEN, chicken[0].label)
        assertEquals("2¼ lb", chicken[0].amount)
        // Counted breasts (USDA: 272 g each) and the extra chicken that tops meals up to protein (ounces, raw) join it.
        val more = ShopMerge.merge(listOf(line(ShopMerge.CHICKEN, 1.0, "lb"), line(ShopMerge.CHICKEN, 2.0, "breast"),
            ShopMerge.Line(ShopMerge.CHICKEN, 20.0, "oz", Dept.MEAT, "r", extra = true)))
        assertEquals(1, more.size)
        assertEquals("3½ lb", more[0].amount)   // 16 + 19.2 + 20 oz = 55.2 oz = 3.45 lb, rounded up to the eighth
        assertTrue(more[0].note, more[0].note.contains("Includes 1¼ lb more to bring meals up to protein"))
        // Teaspoons, tablespoons and cups of the same thing are one volume.
        assertEquals("5 Tbsp", ShopMerge.merge(listOf(line("Vegetable oil", 3.0, "Tbsp", Dept.SPICES), line("Vegetable oil", 6.0, "tsp", Dept.SPICES)))[0].amount)
        assertEquals("½ cup", ShopMerge.merge(listOf(line("Vegetable oil", 4.0, "Tbsp", Dept.SPICES), line("Vegetable oil", 0.25, "cup", Dept.SPICES)))[0].amount)
        // "Turkey or beef" joins the beef already on the list; nearly-equal can sizes are one can.
        val beef = ShopMerge.merge(listOf(line("Lean ground turkey or beef (15% fat)", 1.0, "lb"), line("Lean ground beef (15% fat)", 1.0, "lb")))
        assertEquals(listOf("Lean ground beef (15% fat)" to "2 lb"), beef.map { it.label to it.amount })
        val cans = ShopMerge.merge(listOf(line("Diced tomatoes", 1.0, "can (14.5 oz)", Dept.PANTRY), line("Diced tomatoes", 2.0, "can (15 oz)", Dept.PANTRY)))
        assertEquals("3 cans (14.5–15 oz)", cans[0].amount)
        // Recipes that name cheese or beef less exactly join the item already on the list.
        val cheese = ShopMerge.merge(listOf(line("Cheese (cubed or shredded)", 0.75, "cup", Dept.DAIRY), line("Cheddar cheese (shredded)", 0.5, "cup", Dept.DAIRY)))
        assertEquals(listOf("Cheddar cheese (shredded)" to "1¼ cups"), cheese.map { it.label to it.amount })
        val ground = ShopMerge.merge(listOf(line("Ground beef", 1.0, "lb"), line("Lean ground beef", 1.0, "lb"), line("Lean ground beef (15% fat)", 1.0, "lb")))
        assertEquals(listOf("Lean ground beef (15% fat)" to "3 lb"), ground.map { it.label to it.amount })
        // A real week: salsa chicken + white chicken chili + the extra chicken → a single chicken line, in pounds.
        val menu = MealPrep.menu(10, listOf(PrepPick("salsa-chicken", 7), PrepPick("white-chicken-chili", 7)))
        val list = MealPrep.shoppingList(Plan.weekDays(10), menu, emptyMap())
        val meat = list.filter { it.dept == Dept.MEAT && it.label.contains("hicken") }
        assertEquals(meat.toString(), 1, meat.size)
        assertTrue(meat[0].amount, meat[0].amount.endsWith(" lb"))
        val expectedOz = menu.batches.sumOf { b -> b.recipe.ingredients.filter { it.item.contains("hicken") && it.unit == "lb" }.sumOf { it.amount!! * 16 * b.batches } } +
            menu.batches.sumOf { b -> (b.portion?.topUpUnits ?: 0.0) * b.meals }
        assertEquals(unitAmount(Math.ceil(expectedOz / 16 * 8 - 1e-6) / 8, "lb"), meat[0].amount)
        // No fuel servings: the list is only what the recipes and meals need.
        assertTrue(list.none { it.label in setOf("Banana", "Plain bagels", "Honey") })
        // A beef week buys no chicken at all: the protein top-up is more beef, in the beef line.
        val beefMenu = MealPrep.menu(10, listOf(PrepPick("cheesy-beef-pasta", 7), PrepPick("one-pan-spaghetti", 7)))
        val beefList = MealPrep.shoppingList(Plan.weekDays(10), beefMenu, emptyMap())
        assertTrue(beefList.toString(), beefList.none { it.dept == Dept.MEAT && it.label.contains("hicken", ignoreCase = true) })
        val beefLine = beefList.single { it.label == "Lean ground beef (15% fat)" }
        assertTrue(beefLine.note, beefLine.note.contains("more to bring meals up to protein"))
        val recipeOz = beefMenu.batches.sumOf { b -> b.recipe.ingredients.filter { it.dept == Dept.MEAT }.sumOf { it.amount!! * 16 * b.batches } }
        val extraOz = beefMenu.batches.sumOf { b -> (b.portion?.topUpUnits ?: 0.0) * b.meals }
        assertTrue(extraOz > 0)
        assertEquals(unitAmount(Math.ceil((recipeOz + extraOz) / 16 * 8 - 1e-6) / 8, "lb"), beefLine.amount)
    }

    @Test fun noFishOrPorkAnywhere() {
        val words = listOf("pork", "fish", "salmon", "tuna", "bacon", "ham ", "sausage", "shrimp")
        for (r in allRecipes.values) {
            val text = (listOf(r.title) + r.ingredients.map { it.line + " " + it.item }).joinToString(" ")
            for (w in words) assertFalse("$w in ${r.title}", text.contains(w, ignoreCase = true))
        }
        for (m in Nutrition.fuelOptions + Nutrition.breakfast) {
            val text = (m.items.map { it.food.usdaName + " " + it.label } + m.name).joinToString(" ")
            for (w in words) assertFalse("$w in ${m.name}", text.contains(w, ignoreCase = true))
        }
    }

    @Test fun theMenuActuallyDeliversTheDeficit() {
        // Over every cutting day of the plan: what the menu provides (that day's three meals + fuel servings at 250 kcal)
        // against maintenance — with the default menus and with a deck pick. Rounding to whole fuel servings must not
        // eat the deficit or deepen it.
        for (picks in listOf(null, listOf(PrepPick("one-pan-spaghetti", 7), PrepPick("white-chicken-chili", 7)))) {
            val days = Plan.days.filter { it.date >= LocalDate.of(2026, 11, 16) && Nutrition.cuttingDay(it) }
            var eaten = 0.0; var maintenance = 0.0; var protein = 0.0
            for (d in days) {
                val menu = MealPrep.menu(d.week, picks)
                val t = Nutrition.target(p, d, menu)
                val meals = MealSlot.entries.map { menu.meal(it, d.date.dayOfWeek).macros }
                eaten += meals.sumOf { it.kcal } + t.fuelServings * Nutrition.FUEL_KCAL
                protein += meals.sumOf { it.protein }
                maintenance += t.maintenanceKcal
            }
            val deficit = 1 - eaten / maintenance
            assertTrue("deficit $deficit", deficit in 0.16..0.20)
            assertTrue("protein ${protein / days.size}", protein / days.size >= 160)
        }
    }

    @Test fun weighInAdvice() {
        assertNull(Nutrition.weighInAdvice(listOf(WeighIn(30, 184.0))))
        assertTrue(Nutrition.weighInAdvice(listOf(WeighIn(30, 184.0), WeighIn(37, 183.0)))!!.contains("on track"))
        assertTrue(Nutrition.weighInAdvice(listOf(WeighIn(30, 184.0), WeighIn(37, 181.0)))!!.contains("Add a fuel serving"))
    }
}

class StrengthMoveTest {
    private val mon = Plan.dayOn(LocalDate.of(2026, 11, 23))!!   // 3 mi easy + strength
    private val tue = Plan.dayOn(LocalDate.of(2026, 11, 24))!!   // rest

    @Test fun movingMondayStrengthToTuesday() {
        assertTrue(mon.strength.isPlanned && !tue.strength.isPlanned)
        assertTrue(Plan.canMoveStrength(mon.index, emptyMap()))
        val plan = Plan.withStrengthMoves(mapOf(mon.index to tue.index))
        assertFalse(plan[mon.index].strength.isPlanned)
        assertEquals(mon.strength, plan[tue.index].strength)
        assertEquals(mon.miles, plan[mon.index].miles, 0.0)          // the run stays on Monday
        assertTrue(plan[tue.index].isTrainingDay)
        // Monday with just the run logged now counts as done, not partial.
        assertEquals(DayStatus.DONE, completionStatus(plan[mon.index], RunLog(3.0), emptyList()))
        // Can't move it twice, and can't move onto a day that already has strength.
        assertFalse(Plan.canMoveStrength(mon.index, mapOf(mon.index to tue.index)))
        val wed = Plan.dayOn(LocalDate.of(2026, 11, 25))!!
        val thu = Plan.dayOn(LocalDate.of(2026, 11, 26))!!
        assertFalse(Plan.canMoveStrength(wed.index, emptyMap()))        // Wednesday has no strength
        assertTrue(thu.strength.isPlanned)
        val schedule = Schedule(emptyMap(), Settings(), mon.date, plan)
        assertEquals(mon.strength, schedule[tue.index]!!.day.strength)
    }
}

class DaySwapTest {
    @Test fun thanksgivingWorkoutSwapsWithFridayRest() {
        val thu = Plan.dayOn(LocalDate.of(2026, 11, 26))!!   // 3 mi easy + strength
        val fri = Plan.dayOn(LocalDate.of(2026, 11, 27))!!   // rest
        assertTrue(thu.isTrainingDay && !fri.isTrainingDay)
        assertTrue(Plan.canSwapDay(thu.index, emptySet(), emptyMap()))
        val plan = Plan.withStrengthMoves(emptyMap(), setOf(thu.index))
        assertFalse(plan[thu.index].isTrainingDay)
        assertEquals(thu.miles, plan[fri.index].miles, 0.0)
        assertEquals(thu.strength, plan[fri.index].strength)
        assertEquals(thu.text, plan[fri.index].text)
        assertEquals(fri.date, plan[fri.index].date)               // dates don't move
        assertFalse(Plan.canSwapDay(thu.index, setOf(thu.index), emptyMap()))
        assertFalse(Plan.canSwapDay(fri.index, setOf(thu.index), emptyMap()))
        // Can't swap onto a training day.
        val wed = Plan.dayOn(LocalDate.of(2026, 11, 25))!!
        assertFalse(Plan.canSwapDay(wed.index, emptySet(), emptyMap()))
        val s = Schedule(emptyMap(), Settings(), thu.date, plan)
        assertEquals(thu.run, s[fri.index]!!.day.run)
    }
}


class AvailabilityTest {
    private val settings = Settings()
    private val plan = Plan.withStrengthMoves(emptyMap(), Plan.effectiveSwaps(settings, emptySet(), emptyMap()))
    private fun day(y: Int, m: Int, d: Int) = plan[Plan.indexOf(LocalDate.of(y, m, d))]
    private fun blocked(d: PlannedDay) = settings.blockedDays.any { it.matches(d.date) }

    @Test fun rulesMatchTheRightDates() {
        val thu = BlockedDay(2, java.time.DayOfWeek.THURSDAY)
        assertTrue(thu.matches(LocalDate.of(2027, 1, 14)) && thu.matches(LocalDate.of(2027, 3, 11)))
        assertFalse(thu.matches(LocalDate.of(2027, 1, 7)) || thu.matches(LocalDate.of(2027, 1, 21)))
        assertTrue(BlockedDay(1, java.time.DayOfWeek.TUESDAY).matches(LocalDate.of(2027, 2, 2)))
        assertTrue(BlockedDay(3, java.time.DayOfWeek.TUESDAY).matches(LocalDate.of(2027, 4, 20)))
        assertEquals("1st & 3rd Tue, 2nd Thu", Availability.summary(Availability.DEFAULT))
        assertEquals(BlockedDay(3, java.time.DayOfWeek.TUESDAY), BlockedDay.parse("3-TUESDAY"))
    }

    @Test fun everyBlockedDayFromTomorrowIsFree() {
        val blockedDays = plan.filter { it.date >= Availability.FROM && blocked(it) }
        assertEquals(14, blockedDays.size)   // 9 Tuesdays (already rest days) + 5 second Thursdays
        assertTrue(blockedDays.all { !it.isTrainingDay })
        // Thu Dec 10 2026, the day the rules start, is itself a 2nd Thursday: its run + strength moves to Friday.
        assertEquals(RunKind.REST, day(2026, 12, 10).run)
        val thu = Plan.days[Plan.indexOf(LocalDate.of(2026, 12, 10))]
        assertEquals(thu.miles, day(2026, 12, 11).miles, 0.0)
        assertEquals(StrengthKind.PHASE1, day(2026, 12, 11).strength)
        // Before the rules start nothing changes (Thu Nov 12 was a 2nd Thursday).
        assertEquals(Plan.days[Plan.indexOf(LocalDate.of(2026, 11, 12))], day(2026, 11, 12))
    }

    @Test fun eachThursdayWorkoutMovesWholeToFriday() {
        for ((thu, fri) in listOf(LocalDate.of(2027, 1, 14) to LocalDate.of(2027, 1, 15), LocalDate.of(2027, 2, 11) to LocalDate.of(2027, 2, 12),
            LocalDate.of(2027, 3, 11) to LocalDate.of(2027, 3, 12), LocalDate.of(2027, 4, 8) to LocalDate.of(2027, 4, 9))) {
            val orig = Plan.days[Plan.indexOf(thu)]
            val moved = plan[Plan.indexOf(fri)]
            assertEquals(orig.miles, moved.miles, 0.0); assertEquals(orig.run, moved.run); assertEquals(orig.strength, moved.strength)
            assertEquals(RunKind.REST, plan[Plan.indexOf(thu)].run)
        }
        assertEquals(StrengthKind.PHASE2, day(2027, 1, 15).strength)
        assertEquals(StrengthKind.ABS, day(2027, 2, 12).strength)
        assertEquals(StrengthKind.PHASE3, day(2027, 3, 12).strength)
        assertEquals(StrengthKind.ABS, day(2027, 4, 9).strength)
    }

    @Test fun noWeekLosesTraining() {
        // Same miles, quality runs, long run, strength and ab sessions in every week; nothing just removed.
        for (w in 0..27) {
            val before = Plan.weekDays(w); val after = plan.filter { it.week == w }
            assertEquals("week $w miles", before.sumOf { it.miles }, after.sumOf { it.miles }, 1e-9)
            assertEquals("week $w runs", before.map { it.run }.sorted(), after.map { it.run }.sorted())
            assertEquals("week $w strength", before.map { it.strength }.sorted(), after.map { it.strength }.sorted())
            assertEquals("week $w MP miles", before.sumOf { it.mpMiles }, after.sumOf { it.mpMiles }, 1e-9)
        }
        // A rest day still follows every quality session, and two hard days never touch (plan ground rule).
        for (d in plan.filter { it.date >= Availability.FROM && it.run.isKey && it.run != RunKind.RACE }) {
            val next = plan[d.index + 1]
            assertFalse("${d.date}", next.run.isKey || next.run == RunKind.LONG)
        }
    }

    @Test fun manualSwapsAndMovesCantLandOnABlockedDay() {
        val mon = Plan.indexOf(LocalDate.of(2026, 12, 14))   // strength Monday; Tue Dec 15 is the 3rd Tuesday
        assertFalse(Plan.canSwapDay(mon, emptySet(), emptyMap(), settings))
        assertFalse(Plan.canMoveStrength(mon, emptyMap(), emptySet(), settings))
        val free = settings.copy(blockedDays = emptySet())
        assertTrue(Plan.canSwapDay(mon, emptySet(), emptyMap(), free))
        assertTrue(Plan.canMoveStrength(mon, emptyMap(), emptySet(), free))
        // A 2nd Tuesday is fine.
        val mon2 = Plan.indexOf(LocalDate.of(2027, 1, 11))
        assertTrue(Plan.canMoveStrength(mon2, emptyMap(), emptySet(), settings))
    }

    @Test fun freeAfterAllPutsTheWorkoutBack() {
        val thu = Plan.indexOf(LocalDate.of(2027, 1, 14))
        val s = settings.copy(freeDays = setOf(thu))
        assertFalse(thu in Plan.blockedSwaps(s, emptySet(), emptyMap()))
        assertEquals(Plan.days[thu], Plan.withStrengthMoves(emptyMap(), Plan.effectiveSwaps(s, emptySet(), emptyMap()))[thu])
    }

    @Test fun scheduleKeepsBlockedDaysFreeEvenFromThePlainPlan() {
        // The schedule also guards days copied in by a repeated week; here it starts from the unswapped plan.
        val sched = Schedule(emptyMap(), settings, LocalDate.of(2026, 12, 10), Plan.days)
        assertFalse(sched.on(LocalDate.of(2027, 1, 14))!!.day.isTrainingDay)
        assertEquals(StrengthKind.PHASE2, sched.on(LocalDate.of(2027, 1, 15))!!.day.strength)
    }

    @Test fun postureHoldsGetNoLoadOrEffortAdvice() {
        val nod = strengthSession(StrengthKind.PHASE2, SessionOptions(posture = true))!!.items.first { it.exercise.id == "chin_nod" }
        val full = ExerciseLog("chin_nod", listOf(SetLog(0.0, 10)), bodyweight = true)
        val tips = strengthFeedback(nod, full, null, StrengthKind.PHASE2)
        assertEquals(listOf(TipLevel.GREAT), tips.map { it.level })
        val short = ExerciseLog("chin_nod", listOf(SetLog(0.0, 6)), bodyweight = true)
        val t2 = strengthFeedback(nod, short, null, StrengthKind.PHASE2)
        assertEquals(TipLevel.INFO, t2.single().level)
        assertTrue(t2.single().text.contains("10 × 10-s holds"))
        assertFalse(t2.single().text.contains("heavy"))
        // Every exercise outside the posture pair still gets the effort question.
        assertTrue(Exercises.routine.none { it.controlWork })
        assertTrue(Exercises.proneYRaise.controlWork && Exercises.chinNod.controlWork)
    }

    @Test fun changingBlockedDaysLeavesThePastAlone() {
        val today = Plan.indexOf(LocalDate.of(2027, 1, 20))
        val old = Settings()
        fun past(set: Set<Int>) = set.filter { it + 1 < today }.toSet()
        fun future(set: Set<Int>) = set.filter { it >= today }.toSet()
        val before = Plan.effectiveSwaps(old, emptySet(), emptyMap())
        assertTrue("the default rules swapped some past days", past(before).isNotEmpty())
        // Dropping every rule: past swaps stay, future ones go.
        val (s1, w1) = Plan.keepPastSwaps(old, old.copy(blockedDays = emptySet()), emptySet(), emptyMap(), today)
        val after1 = Plan.effectiveSwaps(s1, w1, emptyMap())
        assertEquals(past(before), past(after1))
        assertTrue(future(after1).isEmpty())
        // Adding a rule (every 1st and 2nd Monday): nothing in the past moves, the future follows the new rules.
        val more = old.copy(blockedDays = old.blockedDays + BlockedDay(1, java.time.DayOfWeek.MONDAY) + BlockedDay(2, java.time.DayOfWeek.MONDAY))
        val (s2, w2) = Plan.keepPastSwaps(old, more, emptySet(), emptyMap(), today)
        val after2 = Plan.effectiveSwaps(s2, w2, emptyMap())
        assertEquals(past(before), past(after2))
        assertEquals(future(Plan.effectiveSwaps(more, emptySet(), emptyMap())), future(after2))
        // No change to the rules: nothing is touched.
        assertEquals(old to setOf(3), Plan.keepPastSwaps(old, old, setOf(3), emptyMap(), today))
    }

    @Test fun moreAbVolumeFromDec21AndHistoryKeepsThree() {
        assertEquals(4, ABS_SETS)
        fun abSets(date: LocalDate, kind: StrengthKind): List<Int> =
            strengthSession(kind, InjuryMode.sessionOptions(CalfStatus(), injured = false, date = date))!!.items
                .filter { it.exercise.id in setOf("crunch_weighted", "roman_chair_leg_raise") }.map { it.sets }
        // Phase 2 days already behind you keep the 3 sets they were planned and logged with.
        assertEquals(listOf(3, 3), abSets(LocalDate.of(2026, 12, 17), StrengthKind.PHASE2))
        assertEquals(listOf(4, 4), abSets(LocalDate.of(2026, 12, 21), StrengthKind.PHASE2))
        for (k in listOf(StrengthKind.PHASE3, StrengthKind.ABS, StrengthKind.LIGHT))
            assertEquals(k.name, listOf(4, 4), abSets(LocalDate.of(2027, 2, 15), k))
        // 16 direct ab sets a week, every week with strength from Dec 21 to the taper.
        val from = Plan.indexOf(LocalDate.of(2026, 12, 21))
        for (w in Plan.days[from].week..30) {
            val week = Plan.weekDays(w).filter { it.strength.isPlanned && it.date >= LocalDate.of(2026, 12, 21) }
            if (week.size < 2) continue
            val sets = week.sumOf { d -> strengthSession(d.strength, InjuryMode.sessionOptions(CalfStatus(), false, d.date))!!
                .items.filter { it.exercise.id in setOf("crunch_weighted", "roman_chair_leg_raise") }.sumOf { it.sets } }
            assertEquals("week $w", 16, sets)
        }
        // The failure-set target talks about "the last set", whatever the number of sets.
        val first = failSetTarget(strengthSession(StrengthKind.PHASE2)!!.items.first { it.exercise.id == "crunch_weighted" },
            Plan.dayOn(LocalDate.of(2026, 12, 21))!!, emptyMap())!!
        assertFalse(first.reason.contains("set 3"))
    }

    @Test fun leanOutTrendAndAdvice() {
        val today = Plan.indexOf(LocalDate.of(2027, 1, 10))
        val day = Plan.days[today]
        // No weigh-ins yet: ask for them.
        assertEquals(LeanOut.Status.NEED_DATA, LeanOut.advice(LeanOut.trend(emptyList(), today), day, null).status)
        fun weeks(prev: Double, cur: Double) = (0..6).map { WeighIn(today - 13 + it, prev) } + (0..6).map { WeighIn(today - 6 + it, cur) }
        // 175 → 173.25 is exactly 1% a week: on track.
        val on = LeanOut.trend(weeks(175.0, 173.25), today)!!
        assertEquals(1.0, on.ratePct!!, 1e-9)
        assertEquals(LeanOut.Status.ON_TRACK, LeanOut.advice(on, day, null).status)
        assertEquals(LeanOut.Status.SLOW, LeanOut.advice(LeanOut.trend(weeks(175.0, 174.5), today), day, null).status)
        assertEquals(LeanOut.Status.SLOW, LeanOut.advice(LeanOut.trend(weeks(175.0, 176.0), today), day, null).status)
        assertEquals(LeanOut.Status.FAST, LeanOut.advice(LeanOut.trend(weeks(175.0, 172.0), today), day, null).status)
        // Too few weigh-ins last week: no rate yet.
        val sparse = listOf(WeighIn(today - 10, 175.0)) + (0..6).map { WeighIn(today - 6 + it, 173.0) }
        assertNull(LeanOut.trend(sparse, today)!!.ratePct)
        // At the goal: hold steady.
        assertEquals(LeanOut.Status.GOAL_REACHED, LeanOut.advice(on, day, goalLb = 174.0).status)
        // No deficit in the taper or on the half-marathon day.
        assertEquals(LeanOut.Status.MAINTAIN, LeanOut.advice(on, Plan.dayOn(LocalDate.of(2027, 4, 15))!!, null).status)
        assertEquals(LeanOut.Status.MAINTAIN, LeanOut.advice(on, Plan.dayOn(LocalDate.of(2027, 3, 7))!!, null).status)
        // Protein: 2.2 g/kg, upper part of 1.6–2.4 (Hector & Phillips 2018). 175.3 lb = 79.5 kg → 175 g.
        assertEquals(175, LeanOut.proteinTarget(175.3))
        // 175.3 → 159 lb at 1% a week: 10 weeks.
        assertEquals(10, LeanOut.weeksToGoal(175.3, 159.0))
        assertNull(LeanOut.weeksToGoal(158.0, 159.0))
    }

    @Test fun proteinPlanIsReachableWithOrdinaryFood() {
        // The Food tab's breakfast + two prepped meals already land near the 2.2 g/kg aim at today's weight.
        assertEquals(49, Nutrition.breakfast.macros.protein.roundToInt())
        assertEquals(169, LeanOut.mealsProtein())
        assertTrue(kotlin.math.abs(LeanOut.mealsProtein() - LeanOut.proteinTarget(175.3)) <= 10)
        assertEquals(1736, LeanOut.mealsKcal())
        // Add-ons and backups from USDA values (FoodData.kt) and FoodData Central portion weights.
        assertEquals(listOf(101, 42, 64, 113), LeanOut.addOns.map { it.kcal })   // granola, blueberries, honey, cheddar
        assertEquals(listOf(3, 1, 0, 6), LeanOut.addOns.map { it.proteinG })
        assertEquals(listOf(24, 19, 8), LeanOut.backups.map { it.proteinG })      // cottage cheese, eggs, milk
        assertEquals(listOf(183, 233, 102), LeanOut.backups.map { it.kcal })
        // Floor: 1.6 g/kg (Morton 2018) = 125 g at 175.3 lb.
        assertEquals(125, LeanOut.proteinFloor(175.3))
        // Nothing with pork or fish.
        val all = (LeanOut.addOns + LeanOut.backups).joinToString { it.text.lowercase() }
        assertFalse(listOf("pork", "bacon", "ham", "tuna", "salmon", "fish").any { it in all })
    }
}
