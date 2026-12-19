package com.feidbo.marathon

import com.feidbo.marathon.core.CalfStatus
import com.feidbo.marathon.core.DayStatus
import com.feidbo.marathon.core.Feel
import com.feidbo.marathon.core.MissReason
import com.feidbo.marathon.core.Schedule
import com.feidbo.marathon.core.exerciseHistory
import com.feidbo.marathon.data.AppData
import com.feidbo.marathon.data.Store
import com.feidbo.marathon.timer.Timers
import com.feidbo.marathon.ui.AppViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * A save file written by the previous release (machine routine, no heart rate, no calf data) must load
 * with every log intact, and survive being saved again by this version.
 */
class OldDataTest {
    // Exactly the fields the previous release wrote (Store.encode before this update).
    fun oldFileText() = oldFile

    private val oldFile = """
    {"version":1,"onboarded":true,
     "settings":{"marathonPaceSec":618,"preplanLongestMiles":4},
     "stretch":[0,2,3],
     "logs":[
      {"day":0,"status":"DONE","xp":41,"plannedMiles":2,
       "run":{"distance":2,"pace":630,"effort":4,"pain":false},
       "strength":[
        {"id":"leg_press","rir":3,"sets":[{"w":140,"r":12},{"w":140,"r":12}]},
        {"id":"calf_raise","rir":2,"perSide":true,"sets":[{"w":90,"r":12},{"w":90,"r":12}]},
        {"id":"assisted_pull_up","feel":"RIGHT","sets":[{"w":70,"r":8},{"w":70,"r":8}]},
        {"id":"hip_thrust","rir":3,"sets":[{"w":90,"r":12},{"w":100,"r":11}]},
        {"id":"hip_abduction","sets":[{"w":80,"r":15},{"w":80,"r":15}]},
        {"id":"leg_curl","rir":2,"sets":[{"w":60,"r":12},{"w":60,"r":12}]}
       ]},
      {"day":1,"status":"MISSED","xp":2,"missReason":"BUSY","strength":[]},
      {"day":2,"status":"PARTIAL","xp":15,"plannedMiles":3,
       "run":{"distance":2.5,"pace":615,"segmentPace":600,"effort":5,"pain":true},"strength":[]}
     ]}
    """.trimIndent()

    @Test fun oldFileLoadsIntact() {
        val d = Store.decode(JSONObject(oldFile))
        assertTrue(d.onboarded)
        assertEquals(618, d.settings.marathonPaceSec)
        assertEquals(4.0, d.settings.preplanLongestMiles, 0.0)
        assertNull(d.settings.easyHrCap)
        // Files from before Dec 10 2026 get your blocked days: 1st & 3rd Tuesday, 2nd Thursday.
        assertEquals(com.feidbo.marathon.core.Availability.DEFAULT, d.settings.blockedDays)
        assertEquals(setOf(0, 2, 3), d.stretchDays)
        // Files from before injury mode get the left-foot injury from Dec 14 2026 (your request); nothing else changes.
        assertEquals(listOf(Store.FOOT_INJURY_DEC_14), d.injuries)
        assertEquals(LocalDate.of(2026, 12, 14), com.feidbo.marathon.core.Plan.start.plusDays(d.injuries.single().startDay.toLong()))
        assertEquals(3, d.logs.size)
        // New fields take safe defaults.
        assertEquals(CalfStatus(), d.calf)
        assertTrue(d.calfTests.isEmpty() && d.calfDays.isEmpty())
        assertEquals(0, d.whatsNewSeen)
        assertFalse(d.nutrition.enabled)
        assertTrue(d.mealChecks.isEmpty() && d.shopChecks.isEmpty() && d.weighIns.isEmpty())
        assertTrue(d.strengthMoves.isEmpty())
        assertTrue(d.prepPicks.isEmpty() && d.recipeEdits.isEmpty() && d.cookChecks.isEmpty())

        val day0 = d.logs.getValue(0)
        assertEquals(DayStatus.DONE, day0.status)
        assertEquals(41, day0.xp)
        assertEquals(2.0, day0.plannedMiles!!, 0.0)
        assertEquals(630, day0.run!!.paceSec)
        assertNull(day0.run!!.avgHr)
        assertEquals(listOf("leg_press", "calf_raise", "assisted_pull_up", "hip_thrust", "hip_abduction", "leg_curl"),
            day0.strength.map { it.exerciseId })
        assertTrue(day0.strength[1].perSide)
        assertEquals(Feel.RIGHT, day0.strength[2].feel)
        assertEquals(100.0, day0.strength[3].sets[1].weight, 0.0)
        assertFalse(day0.strength.any { it.bodyweight })

        assertEquals(MissReason.BUSY, d.logs.getValue(1).missReason)
        assertEquals(600, d.logs.getValue(2).run!!.segmentPaceSec)
        assertTrue(d.logs.getValue(2).run!!.pain)
    }

    @Test fun resavingKeepsEverything() {
        val d = Store.decode(JSONObject(oldFile))
        val again = Store.decode(JSONObject(Store.encode(d).toString()))
        assertEquals(d, again)
    }

    private fun tempDir(): java.io.File = java.nio.file.Files.createTempDirectory("store").toFile()

    @Test fun anOldFileOnDiskLoadsAndSurvivesASave() {
        val dir = tempDir()
        java.io.File(dir, "training.json").writeText(oldFile)
        val store = Store(dir)
        val d = store.load()
        assertEquals(Store.decode(JSONObject(oldFile)), d)
        store.save(d)
        assertEquals(d, Store(dir).load())
        // The file that was there before the save is kept as the previous copy.
        assertEquals(d, Store.decode(JSONObject(java.io.File(dir, "training.prev.json").readText())))
    }

    @Test fun aDamagedSaveFileFallsBackToThePreviousCopy() {
        val dir = tempDir()
        val store = Store(dir)
        val d = Store.decode(JSONObject(oldFile))
        store.save(d)
        store.save(d.copy(onboarded = true))
        // Simulate the phone dying mid-write: the main file is cut short.
        val main = java.io.File(dir, "training.json")
        main.writeText(main.readText().take(40))
        val back = Store(dir).load()
        assertEquals(d.logs, back.logs)
        assertTrue(back.onboarded)
        // The damaged file is kept aside, not thrown away.
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("training.corrupt-") })
    }

    @Test fun aSaveAfterRecoveryNeverReplacesTheGoodBackupWithTheDamagedFile() {
        val dir = tempDir()
        val d = Store.decode(JSONObject(oldFile))
        Store(dir).save(d)
        Store(dir).save(d)
        java.io.File(dir, "training.json").writeText("{\"logs\": [")
        val store = Store(dir)
        val back = store.load()
        assertEquals(d, back)
        store.save(back)
        assertEquals(d, Store.decode(JSONObject(java.io.File(dir, "training.prev.json").readText())))
        assertEquals(d, Store(dir).load())
    }

    @Test fun anUnfinishedSaveIsUsedWhenTheMainFileIsGone() {
        val dir = tempDir()
        java.io.File(dir, "training.json.tmp").writeText(oldFile)
        assertEquals(Store.decode(JSONObject(oldFile)), Store(dir).load())
    }

    @Test fun twoDifferentDamagedFilesAreBothKept() {
        val dir = tempDir()
        java.io.File(dir, "training.json").writeText("{bad one")
        Store(dir).load()
        java.io.File(dir, "training.json").writeText("{bad two")
        Store(dir).load()
        assertEquals(2, dir.listFiles()!!.count { it.name.startsWith("training.corrupt-") })
    }

    @Test fun leanOutGoalIsOptionalAndRoundTrips() {
        // Files saved before the lean-out goal have none, and their weigh-ins load unchanged.
        val old = Store.decode(JSONObject(oldFile))
        assertNull(old.settings.leanGoalLb)
        val withGoal = old.copy(
            settings = old.settings.copy(leanGoalLb = 159.0),
            weighIns = listOf(com.feidbo.marathon.core.WeighIn(64, 175.3), com.feidbo.marathon.core.WeighIn(65, 175.0)),
        )
        val again = Store.decode(JSONObject(Store.encode(withGoal).toString()))
        assertEquals(withGoal, again)
        // Clearing the goal writes nothing, so it reads back as no goal.
        val cleared = Store.encode(withGoal.copy(settings = withGoal.settings.copy(leanGoalLb = null)))
        assertFalse(cleared.getJSONObject("settings").has("leanGoalLb"))
        assertNull(Store.decode(cleared).settings.leanGoalLb)
    }

    @Test fun newFieldsRoundTrip() {
        val d = Store.decode(JSONObject(oldFile))
        val withNew: AppData = d.copy(
            settings = d.settings.copy(easyHrCap = 152, freeDays = setOf(90),
                blockedDays = setOf(com.feidbo.marathon.core.BlockedDay(2, java.time.DayOfWeek.THURSDAY))),
            calf = CalfStatus(flagged = true, stage = 2, side = com.feidbo.marathon.core.Side.RIGHT, sinceDay = 20),
            calfTests = listOf(com.feidbo.marathon.core.CalfTest(21, soreReps = 18, otherReps = 31, hops = null)),
            calfDays = setOf(20, 21),
            whatsNewSeen = 2,
            strengthMoves = mapOf(37 to 38),
            daySwaps = setOf(41),
            nutrition = com.feidbo.marathon.core.NutritionProfile(enabled = true, weightLb = 182.5, age = 33, bodyFatPct = 20.5, deficitPct = 15),
            mealChecks = mapOf(20 to setOf("BREAKFAST", "LUNCH", "DINNER", "SNACK", "fuel1"), 21 to setOf("LUNCH")),
            shopChecks = mapOf(5 to setOf("chicken", "rice")),
            prepPicks = mapOf(9 to listOf(com.feidbo.marathon.core.PrepPick("salsa-chicken", 8), com.feidbo.marathon.core.PrepPick("beef-and-broccoli", 6))),
            recipeEdits = mapOf("salsa-chicken" to com.feidbo.marathon.core.RecipeEdit(
                lines = mapOf(0 to com.feidbo.marathon.core.IngredientEdit(1.5, "lb", "Chicken thighs (boneless)"),
                    2 to com.feidbo.marathon.core.IngredientEdit(null, "", "Salt", removed = true)),
                added = listOf(com.feidbo.marathon.core.RecipeIngredient("1 Lime", 1.0, "", "Lime", com.feidbo.marathon.core.Dept.PRODUCE)),
                note = "Extra lime; \"freezes\" well",
            )),
            cookChecks = mapOf(9 to setOf("salsa-chicken")),
            injuries = listOf(
                com.feidbo.marathon.core.Injury(30, "Right shin", cleared = true, endDay = 50, ladderDay = 40,
                    checks = listOf(com.feidbo.marathon.core.FootCheck(30, 4, tender = true, note = "sore \"spot\""),
                        com.feidbo.marathon.core.FootCheck(31, 0)),
                    sessions = listOf(com.feidbo.marathon.core.WalkRunLog(40, 0, true), com.feidbo.marathon.core.WalkRunLog(42, 1, false, 1.25)),
                    crossDays = setOf(31, 33)),
                com.feidbo.marathon.core.Injury(59, "Left foot"),
            ),
            weighIns = listOf(com.feidbo.marathon.core.WeighIn(20, 184.0), com.feidbo.marathon.core.WeighIn(27, 182.5)),
            logs = d.logs + (5 to d.logs.getValue(0).copy(
                dayIndex = 5,
                run = d.logs.getValue(0).run!!.copy(avgHr = 148),
                strength = listOf(com.feidbo.marathon.core.ExerciseLog("split_squat",
                    listOf(com.feidbo.marathon.core.SetLog(0.0, 10)), perSide = true, bodyweight = true)),
            )),
        )
        assertEquals(withNew, Store.decode(JSONObject(Store.encode(withNew).toString())))
    }

    @Test fun oldHistoryStillCountsAfterUpdate() {
        val d = Store.decode(JSONObject(oldFile))
        val today = LocalDate.of(2026, 10, 20)
        val schedule = Schedule(d.logs, d.settings, today)
        val p = AppViewModel.progressFor(d, schedule, today)
        assertTrue("first_lift" in p.badges)
        assertEquals(1, p.strengthSessions)
        // The machine lifts stay in the history the Progress screen and exercise pages read.
        assertEquals(1, exerciseHistory("leg_press", d.logs).size)
        assertEquals(1, exerciseHistory("leg_curl", d.logs).size)
    }

    @Test fun aStretchTimerSavedByTheOldVersionStillRunsItsThreeMinutes() {
        // The old version saved the label "Quad stretch" for a 3-minute, quad-only countdown.
        val segs = Timers.stretchSegments("Quad stretch")
        assertEquals(listOf(90, 90), segs.map { it.seconds })
        assertTrue(segs.all { it.exercise.id == "quad_stretch" })
    }
}

class ReportTest {
    @Test fun reportCoversWhatWasLogged() {
        val file = javaClass.getResource("/old_save.json")?.readText()
        val data = if (file != null) Store.decode(JSONObject(file)) else OldDataTestFixture.data()
        val today = LocalDate.of(2026, 10, 20)
        val schedule = Schedule(data.logs, data.settings, today)
        val text = com.feidbo.marathon.data.progressReport(data, schedule, AppViewModel.progressFor(data, schedule, today), today, "1.18")
        java.io.File("build/sample-progress-report.txt").writeText(text)   // for eyeballing the format
        assertTrue(text.contains("PROGRESS REPORT"))
        assertTrue(text.contains("Fri Oct 16"))                     // plan day 1
        assertTrue(text.contains("2 mi, 10:30/mi, effort 4/10"))     // day 0's run
        assertTrue(text.contains("Leg press (machine): 140 lb × 12, 140 lb × 12"))
        assertTrue(text.contains("MISSED (No time / life got in the way)"))
        assertTrue(text.contains("PAIN"))
        assertTrue(text.contains("NEXT 14 DAYS"))
    }
}

/** The previous release's save file, shared by the tests. */
object OldDataTestFixture {
    fun data(): AppData = Store.decode(JSONObject(OldDataTest().oldFileText()))
}
