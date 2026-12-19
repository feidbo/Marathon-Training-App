package com.feidbo.marathon.data

import android.content.Context
import com.feidbo.marathon.core.CalfStatus
import com.feidbo.marathon.core.CalfTest
import com.feidbo.marathon.core.DayLog
import com.feidbo.marathon.core.DayStatus
import com.feidbo.marathon.core.ExerciseLog
import com.feidbo.marathon.core.Dept
import com.feidbo.marathon.core.Feel
import com.feidbo.marathon.core.FootCheck
import com.feidbo.marathon.core.Injury
import com.feidbo.marathon.core.WalkRunLog
import com.feidbo.marathon.core.IngredientEdit
import com.feidbo.marathon.core.MealSlot
import com.feidbo.marathon.core.MissReason
import com.feidbo.marathon.core.NutritionProfile
import com.feidbo.marathon.core.PrepPick
import com.feidbo.marathon.core.RecipeEdit
import com.feidbo.marathon.core.RecipeIngredient
import com.feidbo.marathon.core.RunLog
import com.feidbo.marathon.core.SetLog
import com.feidbo.marathon.core.Settings
import com.feidbo.marathon.core.Side
import com.feidbo.marathon.core.WeighIn
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Everything the app remembers. Stored as one small JSON file on the device, so it all works offline. */
data class AppData(
    val logs: Map<Int, DayLog> = emptyMap(),
    val stretchDays: Set<Int> = emptySet(),
    val settings: Settings = Settings(),
    val onboarded: Boolean = false,
    /** Calf guidance (docs/decisions.md §4). */
    val calf: CalfStatus = CalfStatus(),
    val calfTests: List<CalfTest> = emptyList(),
    /** Days the calf-guidance exercises were done. */
    val calfDays: Set<Int> = emptySet(),
    /** The newest "What's new" note already shown. */
    val whatsNewSeen: Int = 0,
    /** Meal plan (docs/evidence/nutrition.md). */
    val nutrition: NutritionProfile = NutritionProfile(),
    /** Day → what's been ticked: meal-slot names and "fuel1", "fuel2", … */
    val mealChecks: Map<Int, Set<String>> = emptyMap(),
    /** Plan week → shopping-list items ticked (food ids). */
    val shopChecks: Map<Int, Set<String>> = emptyMap(),
    val weighIns: List<WeighIn> = emptyList(),
    /** Strength sessions moved to the next day: from-day index → to-day index. */
    val strengthMoves: Map<Int, Int> = emptyMap(),
    /** Days whose whole workout swapped with the rest day after them. */
    val daySwaps: Set<Int> = emptySet(),
    /** Plan week → the recipes you swiped in for that week's prep (none: the default menu). */
    val prepPicks: Map<Int, List<PrepPick>> = emptyMap(),
    /** Recipe id → your ingredient changes and notes, kept for next time. */
    val recipeEdits: Map<String, RecipeEdit> = emptyMap(),
    /** Plan week → recipes cooked on prep day. */
    val cookChecks: Map<Int, Set<String>> = emptyMap(),
    /** Injury mode, oldest first; the last one is on while it has no end day (Injury.kt). */
    val injuries: List<Injury> = emptyList(),
) {
    /** Whether plan day [dayIndex] falls inside injury mode (running paused). */
    fun injuredOn(dayIndex: Int): Boolean = injuries.any { it.covers(dayIndex) }
    /** The injury in progress, if any. */
    val activeInjury: Injury? get() = injuries.lastOrNull()?.takeIf { it.active }
    /** The schedule for [today]: the plan as you'll do it, adapted to your logs and any injury. */
    fun schedule(today: java.time.LocalDate) = com.feidbo.marathon.core.Schedule(logs, settings, today, planDays, injuries)
    /** Days with cross-training or a walk-run done (they earn XP like the calf work). */
    val recoveryDays: Set<Int> get() = injuries.flatMap { i -> i.crossDays + i.sessions.map { it.dayIndex } }.toSet()
    /** Your swaps plus the automatic ones off days you can't train (Availability). */
    val effectiveSwaps: Set<Int>
        get() = com.feidbo.marathon.core.Plan.effectiveSwaps(settings, daySwaps, strengthMoves)
    /** The plan as the runner will actually do it, with swaps and moved strength sessions. */
    val planDays: List<com.feidbo.marathon.core.PlannedDay>
        get() = com.feidbo.marathon.core.Plan.withStrengthMoves(strengthMoves, effectiveSwaps)
    /** Days with all four meals ticked. */
    val mealDays: Set<Int> get() = mealChecks.filterValues { c -> MealSlot.entries.all { it.name in c } }.keys
}

/** A strength session in progress: everything typed and ticked so far, saved as you go. */
data class StrengthDraft(val dayIndex: Int, val exercises: List<DraftExercise>)
data class DraftExercise(
    val id: String,
    val sets: List<DraftSet>,
    val rir: Int?,
    val skipped: Boolean,
    val bodyweight: Boolean = false,
)
data class DraftSet(val weight: String, val reps: String, val done: Boolean)

/**
 * Reads and writes the save file in [dir] (the app's private files folder on the phone).
 *
 * Saving never leaves you without a readable copy: the new file is written beside the old one, flushed to
 * storage, and only then swapped in, and the last good file is kept as `training.prev.json`. If the main file
 * can't be read, loading falls back to the unfinished new file and then to that previous copy, and every
 * unreadable file is kept under its own name (never overwritten) so nothing is thrown away.
 */
class Store(private val dir: File) {
    constructor(context: Context) : this(context.filesDir)

    private val file = File(dir, "training.json")
    private val tmpFile = File(dir, "training.json.tmp")
    private val prevFile = File(dir, "training.prev.json")
    private val draftFile = File(dir, "strength_draft.json")

    fun loadDraft(): StrengthDraft? = try {
        if (!draftFile.exists()) null else JSONObject(draftFile.readText()).let { o ->
            val ex = o.getJSONArray("exercises")
            StrengthDraft(o.getInt("day"), (0 until ex.length()).map { i ->
                val e = ex.getJSONObject(i)
                val sets = e.getJSONArray("sets")
                DraftExercise(
                    e.getString("id"),
                    (0 until sets.length()).map { j ->
                        val s = sets.getJSONObject(j)
                        DraftSet(s.optString("w"), s.optString("r"), s.optBoolean("done"))
                    },
                    if (e.has("rir")) e.getInt("rir") else null,
                    e.optBoolean("skipped"),
                    e.optBoolean("bw"),
                )
            })
        }
    } catch (e: Exception) {
        null
    }

    fun saveDraft(d: StrengthDraft) {
        val o = JSONObject().put("day", d.dayIndex).put("exercises", JSONArray().apply {
            d.exercises.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    e.rir?.let { put("rir", it) }
                    put("skipped", e.skipped)
                    if (e.bodyweight) put("bw", true)
                    put("sets", JSONArray().apply {
                        e.sets.forEach { s -> put(JSONObject().put("w", s.weight).put("r", s.reps).put("done", s.done)) }
                    })
                })
            }
        })
        writeSafely(File(dir, "strength_draft.json.tmp"), draftFile, o.toString())
    }

    fun clearDraft() {
        draftFile.delete()
    }

    /** Your saved data: the main file, else an unfinished save, else the previous good copy, else a fresh start. */
    fun load(): AppData {
        for (f in listOf(file, tmpFile, prevFile)) {
            if (!f.exists()) continue
            try {
                return decode(JSONObject(f.readText())).also { mainIsGood = f == file }
            } catch (e: Exception) {
                keepUnreadable(f)
            }
        }
        return AppData()
    }

    fun save(data: AppData) {
        val text = encode(data).toString()
        // Keep the current file as the previous copy, but only if it is readable: a damaged file must never
        // replace a good backup.
        if (file.exists() && (mainIsGood || readable(file))) {
            try { file.copyTo(prevFile, overwrite = true) } catch (_: Exception) {}
        }
        writeSafely(tmpFile, file, text)
        mainIsGood = true
    }

    /** True once this Store has read or written the main file successfully, so it needn't be checked again. */
    private var mainIsGood = false

    private fun readable(f: File) = try { decode(JSONObject(f.readText())); true } catch (_: Exception) { false }

    /** Copy an unreadable file aside under a name taken from its contents, so no copy overwrites another. */
    private fun keepUnreadable(f: File) {
        try {
            val bytes = f.readBytes()
            val crc = java.util.zip.CRC32().apply { update(bytes) }.value
            val copy = File(dir, "training.corrupt-%08x.json".format(crc))
            if (!copy.exists()) copy.writeBytes(bytes)
        } catch (_: Exception) {}
    }

    /** Write [text] to [tmp], flush it to storage, then swap it in for [target] in one step. */
    private fun writeSafely(tmp: File, target: File, text: String) {
        java.io.FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    companion object Codec {
        /** JSON for [d]; also used by the tests that check old files still load. */
        internal fun encode(d: AppData) = JSONObject().apply {
            put("version", 1)
            put("onboarded", d.onboarded)
            put("settings", JSONObject().apply {
                put("marathonPaceSec", d.settings.marathonPaceSec)
                put("preplanLongestMiles", d.settings.preplanLongestMiles)
                d.settings.halfTimeSec?.let { put("halfTimeSec", it) }
                d.settings.easyHrCap?.let { put("easyHrCap", it) }
            put("yogaUrl", d.settings.yogaUrl)
            put("blockedDays", JSONArray(d.settings.blockedDays.map { it.key }.sorted()))
            put("freeDays", JSONArray(d.settings.freeDays.sorted()))
            d.settings.leanGoalLb?.let { put("leanGoalLb", it) }
            })
            if (d.whatsNewSeen > 0) put("whatsNewSeen", d.whatsNewSeen)
            put("calf", JSONObject().apply {
                put("flagged", d.calf.flagged)
                put("stage", d.calf.stage)
                put("side", d.calf.side.name)
                d.calf.sinceDay?.let { put("since", it) }
            })
            put("calfDays", JSONArray(d.calfDays.sorted()))
        put("nutrition", JSONObject().apply {
            val n = d.nutrition
            put("enabled", n.enabled); put("weightLb", n.weightLb); put("heightIn", n.heightIn); put("age", n.age)
            put("male", n.male); put("bodyFatPct", n.bodyFatPct); put("activityFactor", n.activityFactor); put("deficitPct", n.deficitPct)
        })
        fun checks(m: Map<Int, Set<String>>) = JSONObject().apply { m.forEach { (k, v) -> if (v.isNotEmpty()) put(k.toString(), JSONArray(v.sorted())) } }
        put("mealChecks", checks(d.mealChecks))
        put("shopChecks", checks(d.shopChecks))
        put("cookChecks", checks(d.cookChecks))
        put("prepPicks", JSONObject().apply {
            d.prepPicks.forEach { (w, picks) ->
                if (picks.isNotEmpty()) put(w.toString(), JSONArray().apply { picks.forEach { put(JSONObject().put("r", it.recipeId).put("m", it.meals)) } })
            }
        })
        put("recipeEdits", JSONObject().apply {
            d.recipeEdits.forEach { (id, e) -> if (!e.isEmpty) put(id, encodeEdit(e)) }
        })
        put("daySwaps", JSONArray(d.daySwaps.sorted()))
        put("injuries", JSONArray().apply { d.injuries.forEach { put(encodeInjury(it)) } })
        put("strengthMoves", JSONObject().apply { d.strengthMoves.forEach { (k, v) -> put(k.toString(), v) } })
        put("weighIns", JSONArray().apply { d.weighIns.forEach { put(JSONObject().put("day", it.dayIndex).put("lb", it.lb)) } })
            put("calfTests", JSONArray().apply {
                d.calfTests.forEach { t ->
                    put(JSONObject().apply {
                        put("day", t.dayIndex)
                        t.soreReps?.let { put("sore", it) }
                        t.otherReps?.let { put("other", it) }
                        t.hops?.let { put("hops", it) }
                        t.hopsSymptomFree?.let { put("hopsOk", it) }
                    })
                }
            })
            put("stretch", JSONArray(d.stretchDays.sorted()))
            put("logs", JSONArray().apply {
                d.logs.values.sortedBy { it.dayIndex }.forEach { log ->
                    put(JSONObject().apply {
                        put("day", log.dayIndex)
                        put("status", log.status.name)
                        put("xp", log.xp)
                        log.missReason?.let { put("missReason", it.name) }
                        log.plannedMiles?.let { put("plannedMiles", it) }
                        log.run?.let { r ->
                            put("run", JSONObject().apply {
                                put("distance", r.distance)
                                r.paceSec?.let { put("pace", it) }
                                r.segmentPaceSec?.let { put("segmentPace", it) }
                                r.effort?.let { put("effort", it) }
                                put("pain", r.pain)
                                r.raceTimeSec?.let { put("raceTime", it) }
                                r.avgHr?.let { put("avgHr", it) }
                            })
                        }
                        put("strength", JSONArray().apply {
                            log.strength.forEach { e ->
                                put(JSONObject().apply {
                                    put("id", e.exerciseId)
                                    e.feel?.let { put("feel", it.name) }
                                    e.rir?.let { put("rir", it) }
                                    if (e.perSide) put("perSide", true)
                                    if (e.bodyweight) put("bw", true)
                                    put("sets", JSONArray().apply {
                                        e.sets.forEach { s -> put(JSONObject().put("w", s.weight).put("r", s.reps)) }
                                    })
                                })
                            }
                        })
                    })
                }
            })
        }

        internal fun decode(o: JSONObject): AppData {
            val s = o.optJSONObject("settings")
            val settings = if (s == null) Settings() else Settings(
                marathonPaceSec = s.optInt("marathonPaceSec", 618),
                preplanLongestMiles = s.optDouble("preplanLongestMiles", 3.5),
                halfTimeSec = s.optIntOrNull("halfTimeSec"),
                easyHrCap = s.optIntOrNull("easyHrCap"),
            yogaUrl = s.optString("yogaUrl").takeIf { it.startsWith("http") } ?: com.feidbo.marathon.core.DEFAULT_YOGA_URL,
            // Older files have no blocked days: they get your rule (1st & 3rd Tue, 2nd Thu).
            blockedDays = s.optJSONArray("blockedDays")?.let { a ->
                (0 until a.length()).mapNotNull { com.feidbo.marathon.core.BlockedDay.parse(a.optString(it)) }.toSet()
            } ?: com.feidbo.marathon.core.Availability.DEFAULT,
            freeDays = s.optJSONArray("freeDays")?.let { a -> (0 until a.length()).mapNotNull { a.optInt(it, -1).takeIf { d -> d >= 0 } }.toSet() }
                ?: emptySet(),
            leanGoalLb = s.optDouble("leanGoalLb", Double.NaN).takeIf { !it.isNaN() && it > 0 },
            )
            val stretch = o.optJSONArray("stretch")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() } ?: emptySet()
            val logs = mutableMapOf<Int, DayLog>()
            val arr = o.optJSONArray("logs") ?: JSONArray()
            for (i in 0 until arr.length()) {
                // One unreadable entry is skipped rather than losing the whole history.
                val l = arr.optJSONObject(i) ?: continue
                val status = enumOrNull<DayStatus>(l.optString("status")) ?: continue
                try {
                    val run = l.optJSONObject("run")?.let { r ->
                        RunLog(
                            distance = r.getDouble("distance"),
                            paceSec = r.optIntOrNull("pace"),
                            segmentPaceSec = r.optIntOrNull("segmentPace"),
                            effort = r.optIntOrNull("effort"),
                            pain = r.optBoolean("pain"),
                            raceTimeSec = r.optIntOrNull("raceTime"),
                            avgHr = r.optIntOrNull("avgHr"),
                        )
                    }
                    val strength = l.optJSONArray("strength")?.let { a ->
                        (0 until a.length()).map { j ->
                            val e = a.getJSONObject(j)
                            val sets = e.getJSONArray("sets")
                            ExerciseLog(
                                exerciseId = e.getString("id"),
                                sets = (0 until sets.length()).map { k ->
                                    val st = sets.getJSONObject(k)
                                    SetLog(st.getDouble("w"), st.getInt("r"))
                                },
                                feel = enumOrNull<Feel>(e.optString("feel")),
                                rir = e.optIntOrNull("rir"),
                                perSide = e.optBoolean("perSide"),
                                bodyweight = e.optBoolean("bw"),
                            )
                        }
                    } ?: emptyList()
                    val day = l.getInt("day")
                    logs[day] = DayLog(
                        dayIndex = day,
                        status = status,
                        run = run,
                        strength = strength,
                        missReason = enumOrNull<MissReason>(l.optString("missReason")),
                        xp = l.optInt("xp"),
                        plannedMiles = if (l.has("plannedMiles")) l.getDouble("plannedMiles") else null,
                    )
                } catch (_: Exception) {
                    continue
                }
            }
            // Calf data is optional: files saved before this update simply don't have it.
            val calf = try {
                o.optJSONObject("calf")?.let { c ->
                    CalfStatus(
                        flagged = c.optBoolean("flagged"),
                        stage = c.optInt("stage", 1).coerceIn(1, 4),
                        side = enumOrNull<Side>(c.optString("side")) ?: Side.RIGHT,
                        sinceDay = c.optIntOrNull("since"),
                    )
                } ?: CalfStatus()
            } catch (_: Exception) {
                CalfStatus()
            }
            val calfDays = o.optJSONArray("calfDays")?.let { a -> (0 until a.length()).mapNotNull { a.optInt(it, -1).takeIf { d -> d >= 0 } }.toSet() }
                ?: emptySet()
            val calfTests = o.optJSONArray("calfTests")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val t = a.optJSONObject(i) ?: return@mapNotNull null
                    try {
                        CalfTest(
                            dayIndex = t.getInt("day"),
                            soreReps = t.optIntOrNull("sore"),
                            otherReps = t.optIntOrNull("other"),
                            hops = t.optIntOrNull("hops"),
                            hopsSymptomFree = if (t.has("hopsOk")) t.getBoolean("hopsOk") else null,
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
            } ?: emptyList()
            // Meal-plan data is optional too.
        val nutrition = try {
            o.optJSONObject("nutrition")?.let { n ->
                val d = NutritionProfile()
                NutritionProfile(
                    enabled = n.optBoolean("enabled"),
                    weightLb = n.optDouble("weightLb", d.weightLb), heightIn = n.optDouble("heightIn", d.heightIn),
                    age = n.optInt("age", d.age), male = n.optBoolean("male", d.male),
                    bodyFatPct = n.optDouble("bodyFatPct", d.bodyFatPct),
                    activityFactor = n.optDouble("activityFactor", d.activityFactor), deficitPct = n.optInt("deficitPct", d.deficitPct),
                )
            } ?: NutritionProfile()
        } catch (_: Exception) {
            NutritionProfile()
        }
        fun checks(key: String): Map<Int, Set<String>> = try {
            o.optJSONObject(key)?.let { m ->
                m.keys().asSequence().mapNotNull { k ->
                    val a = m.optJSONArray(k) ?: return@mapNotNull null
                    (k.toIntOrNull() ?: return@mapNotNull null) to (0 until a.length()).map { a.getString(it) }.toSet()
                }.toMap()
            } ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
        val weighIns = o.optJSONArray("weighIns")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val w = a.optJSONObject(i) ?: return@mapNotNull null
                try { WeighIn(w.getInt("day"), w.getDouble("lb")) } catch (_: Exception) { null }
            }
        } ?: emptyList()
        val moves = try {
            o.optJSONObject("strengthMoves")?.let { m ->
                m.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to m.getInt(k) } }.toMap()
            } ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
        // Meal-prep picks and recipe edits: optional, and a broken entry is skipped rather than losing the rest.
        val prepPicks = try {
            o.optJSONObject("prepPicks")?.let { m ->
                m.keys().asSequence().mapNotNull { k ->
                    val a = m.optJSONArray(k) ?: return@mapNotNull null
                    val picks = (0 until a.length()).mapNotNull { i ->
                        val p = a.optJSONObject(i) ?: return@mapNotNull null
                        val r = p.optString("r").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                        PrepPick(r, p.optInt("m", 0))
                    }
                    (k.toIntOrNull() ?: return@mapNotNull null) to picks
                }.toMap()
            } ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
        val recipeEdits = try {
            o.optJSONObject("recipeEdits")?.let { m ->
                m.keys().asSequence().mapNotNull { k -> m.optJSONObject(k)?.let { e -> decodeEdit(e)?.let { k to it } } }.toMap()
            } ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
        return AppData(logs, stretch, settings, o.optBoolean("onboarded"), calf, calfTests, calfDays, o.optInt("whatsNewSeen"),
            nutrition, checks("mealChecks"), checks("shopChecks"), weighIns, moves,
            o.optJSONArray("daySwaps")?.let { a -> (0 until a.length()).mapNotNull { a.optInt(it, -1).takeIf { d -> d >= 0 } }.toSet() } ?: emptySet(),
            prepPicks, recipeEdits, checks("cookChecks"), decodeInjuries(o.optJSONArray("injuries")))
        }

        /** Left foot, near the front of the arch: injury mode from Dec 14 2026, as you asked. */
        internal val FOOT_INJURY_DEC_14 = Injury(
            startDay = com.feidbo.marathon.core.Plan.indexOf(java.time.LocalDate.of(2026, 12, 14)),
            area = "Left foot, near the front of the arch",
        )

        private fun encodeInjury(i: Injury) = JSONObject().apply {
            put("start", i.startDay)
            put("area", i.area)
            i.ladderDay?.let { put("ladder", it) }
            if (i.cleared) put("cleared", true)
            i.endDay?.let { put("end", it) }
            put("cross", JSONArray(i.crossDays.sorted()))
            put("checks", JSONArray().apply {
                i.checks.sortedBy { it.dayIndex }.forEach { c ->
                    put(JSONObject().put("day", c.dayIndex).put("pain", c.pain).apply {
                        if (c.tender) put("tender", true)
                        if (c.note.isNotBlank()) put("note", c.note)
                    })
                }
            })
            put("sessions", JSONArray().apply {
                i.sessions.sortedBy { it.dayIndex }.forEach { r ->
                    put(JSONObject().put("day", r.dayIndex).put("level", r.level).put("ok", r.painFree).apply { r.miles?.let { put("mi", it) } })
                }
            })
        }

        /** Files from before injury mode have no "injuries": they get the foot injury from Dec 14 (your request). */
        private fun decodeInjuries(a: JSONArray?): List<Injury> {
            if (a == null) return listOf(FOOT_INJURY_DEC_14)
            return (0 until a.length()).mapNotNull { k ->
                val o = a.optJSONObject(k) ?: return@mapNotNull null
                try {
                    fun ints(key: String) = o.optJSONArray(key)?.let { x -> (0 until x.length()).mapNotNull { x.optInt(it, -1).takeIf { d -> d >= 0 } }.toSet() } ?: emptySet()
                    Injury(
                        startDay = o.getInt("start"),
                        area = o.optString("area"),
                        checks = o.optJSONArray("checks")?.let { x ->
                            (0 until x.length()).mapNotNull { j ->
                                val c = x.optJSONObject(j) ?: return@mapNotNull null
                                if (!c.has("day")) return@mapNotNull null
                                FootCheck(c.getInt("day"), c.optInt("pain", 0).coerceIn(0, 10), c.optBoolean("tender"), c.optString("note"))
                            }
                        } ?: emptyList(),
                        sessions = o.optJSONArray("sessions")?.let { x ->
                            (0 until x.length()).mapNotNull { j ->
                                val r = x.optJSONObject(j) ?: return@mapNotNull null
                                if (!r.has("day")) return@mapNotNull null
                                WalkRunLog(r.getInt("day"), r.optInt("level", 0), r.optBoolean("ok", true),
                                    if (r.has("mi") && !r.isNull("mi")) r.getDouble("mi") else null)
                            }
                        } ?: emptyList(),
                        crossDays = ints("cross"),
                        ladderDay = o.optIntOrNull("ladder"),
                        cleared = o.optBoolean("cleared"),
                        endDay = o.optIntOrNull("end"),
                    )
                } catch (_: Exception) {
                    null
                }
            }
        }

        private fun encodeEdit(e: RecipeEdit) = JSONObject().apply {
            if (e.note.isNotBlank()) put("note", e.note)
            put("lines", JSONObject().apply {
                e.lines.forEach { (i, l) ->
                    put(i.toString(), JSONObject().apply {
                        l.amount?.let { put("a", it) }
                        put("u", l.unit); put("i", l.item)
                        if (l.removed) put("x", true)
                    })
                }
            })
            put("added", JSONArray().apply {
                e.added.forEach { a ->
                    put(JSONObject().apply {
                        a.amount?.let { put("a", it) }
                        put("u", a.unit); put("i", a.item); put("d", a.dept?.name ?: "")
                    })
                }
            })
        }

        private fun decodeEdit(o: JSONObject): RecipeEdit? = try {
            val lines = o.optJSONObject("lines")?.let { m ->
                m.keys().asSequence().mapNotNull { k ->
                    val l = m.optJSONObject(k) ?: return@mapNotNull null
                    (k.toIntOrNull() ?: return@mapNotNull null) to IngredientEdit(
                        if (l.has("a") && !l.isNull("a")) l.getDouble("a") else null, l.optString("u"), l.optString("i"), l.optBoolean("x"))
                }.toMap()
            } ?: emptyMap()
            val added = o.optJSONArray("added")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val x = a.optJSONObject(i) ?: return@mapNotNull null
                    val amount = if (x.has("a") && !x.isNull("a")) x.getDouble("a") else null
                    val item = x.optString("i").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val unit = x.optString("u")
                    RecipeIngredient(listOfNotNull(amount?.let { com.feidbo.marathon.core.unitAmount(it, unit) }, item).joinToString(" "),
                        amount, unit, item, enumOrNull<Dept>(x.optString("d")))
                }
            } ?: emptyList()
            RecipeEdit(lines, added, o.optString("note"))
        } catch (_: Exception) {
            null
        }

        private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null

        private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? =
            enumValues<T>().firstOrNull { it.name == name }
    }
}
