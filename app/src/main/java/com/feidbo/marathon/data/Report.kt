package com.feidbo.marathon.data

import com.feidbo.marathon.core.CalfGuide
import com.feidbo.marathon.core.DayStatus
import com.feidbo.marathon.core.Exercises
import com.feidbo.marathon.core.InjuryMode
import com.feidbo.marathon.core.InjuryPhase
import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.core.MealSlot
import com.feidbo.marathon.core.Plan
import com.feidbo.marathon.core.Progress
import com.feidbo.marathon.core.STRENGTH_NOTE
import com.feidbo.marathon.core.Schedule
import com.feidbo.marathon.core.formatDuration
import com.feidbo.marathon.core.formatMiles
import com.feidbo.marathon.core.formatPace
import com.feidbo.marathon.core.workoutTitle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)

/**
 * A plain-text progress report to share (e.g. paste into a chat for a plan check-in): settings, totals, every
 * plan day so far with what was planned and what was logged, the calf, weigh-ins, and the next two weeks.
 */
fun progressReport(data: AppData, schedule: Schedule, progress: Progress, today: LocalDate, appVersion: String): String = buildString {
    val s = data.settings
    val dayNo = Plan.indexOf(today) + 1
    appendLine("EUGENE MARATHON TRAINING — PROGRESS REPORT")
    appendLine("Generated ${dayFmt.format(today)} ${today.year} · app $appVersion")
    appendLine("Plan day $dayNo of ${Plan.days.size} · ${ChronoUnit.DAYS.between(today, Plan.raceDay)} days to race (${dayFmt.format(Plan.raceDay)})")
    schedule.on(today)?.let { appendLine("Phase ${it.day.phase.number}: ${it.day.phase.title} · plan week ${it.original.week}") }
    appendLine()

    appendLine("SETTINGS")
    appendLine("- Goal marathon pace: ${formatPace(s.marathonPaceSec)} /mi (finish ≈ ${formatDuration((s.marathonPaceSec * 26.2188).toInt())})")
    s.halfTimeSec?.let { appendLine("- Half-marathon time: ${formatDuration(it)}") }
    appendLine("- Easy heart-rate cap: ${s.easyHrCap?.let { "$it bpm" } ?: "not set"}")
    appendLine("- Days you can't train: ${com.feidbo.marathon.core.Availability.summary(s.blockedDays)} of each month" +
        if (s.freeDays.isNotEmpty()) " (free after all on ${s.freeDays.sorted().joinToString(", ") { dayFmt.format(Plan.days[it].date) }})" else "")
    appendLine("- Longest run in the 30 days before the plan: ${formatMiles(s.preplanLongestMiles)} mi")
    appendLine()

    appendLine("TOTALS")
    appendLine("- Workouts done: ${progress.workoutsDone} of ${progress.workoutsPlannedSoFar} planned so far")
    appendLine("- Miles run: ${formatMiles(Math.round(progress.totalMiles * 10) / 10.0)} · longest run ${formatMiles(progress.longestRun)} mi")
    appendLine("- Strength sessions: ${progress.strengthSessions}")
    appendLine("- Streak ${progress.streak} (best ${progress.bestStreak}) · level ${progress.level.level} ${progress.level.name} · ${progress.xp} XP · ${progress.badges.size} badges")
    appendLine("- Yoga/stretch days: ${data.stretchDays.count { it <= Plan.indexOf(today) }}")
    appendLine()

    if (schedule.notices.isNotEmpty()) {
        appendLine("PLAN CHANGES MADE BY THE APP")
        schedule.notices.forEach { appendLine("- $it") }
        appendLine()
    }

    appendLine("DAY BY DAY (planned → logged)")
    for (sd in schedule.days.filter { it.date <= today }) {
        val d = sd.day
        val log = data.logs[d.index]
        val planned = when {
            d.run.isRun && d.strength.isPlanned -> "${workoutTitle(d)} ${formatMiles(d.miles)} mi + ${d.strength.short}"
            d.run.isRun -> "${workoutTitle(d)} ${formatMiles(d.miles)} mi"
            d.strength.isPlanned -> d.strength.short.replaceFirstChar { it.uppercase() }
            else -> "Rest"
        } + when {
            sd.adjustments.any { it.kind == com.feidbo.marathon.core.AdjustmentKind.INJURY } ->
                " (injury mode; plan said ${workoutTitle(sd.original).lowercase()} ${formatMiles(sd.original.miles)} mi)"
            sd.isAdjusted && sd.original.miles != d.miles -> " (plan said ${formatMiles(sd.original.miles)})"
            else -> ""
        }
        val result = when {
            log == null && d.isTrainingDay -> if (d.date < today) "NOT LOGGED" else "not logged yet"
            log == null -> "—"
            log.status == DayStatus.MISSED -> "MISSED (${log.missReason?.label ?: "no reason"})"
            else -> buildList {
                add(if (log.status == DayStatus.DONE) "done" else "partial")
                log.run?.let { r ->
                    add(buildList {
                        add("${formatMiles(r.distance)} mi")
                        r.paceSec?.let { add("${formatPace(it)}/mi") }
                        r.segmentPaceSec?.let { add("segment ${formatPace(it)}/mi") }
                        r.raceTimeSec?.let { add("time ${formatDuration(it)}") }
                        r.avgHr?.let { add("HR $it") }
                        r.effort?.let { add("effort $it/10") }
                        if (r.pain) add("PAIN")
                    }.joinToString(", "))
                }
            }.joinToString(" · ")
        }
        val extras = buildList {
            if (d.index in data.stretchDays) add("yoga")
            if (d.index in data.calfDays) add("calf work")
            for (inj in data.injuries.filter { it.covers(d.index) }) {
                inj.checkOn(d.index)?.let { add("foot " + InjuryMode.describe(it)) }
                if (d.index in inj.crossDays) add("cross-trained")
                inj.sessionOn(d.index)?.let { r ->
                    val l = InjuryMode.ladder.getOrNull(r.level)
                    add("walk-run ${if (l?.isWalk == true) "walking test" else "level ${r.level}"} (${l?.short ?: "?"})" +
                        (r.miles?.let { ", ${formatMiles(it)} mi" } ?: "") + if (r.painFree) ", pain-free" else ", HURT")
                }
            }
            data.mealChecks[d.index]?.let { c ->
                val meals = MealSlot.entries.count { it.name in c }
                if (meals > 0) add("meals $meals/${MealSlot.entries.size}")
            }
        }
        appendLine("${dayFmt.format(d.date)} | $planned | $result" + if (extras.isNotEmpty()) " | ${extras.joinToString(", ")}" else "")
        log?.strength?.filter { e -> e.sets.any { it.reps > 0 } }?.forEach { e ->
            val name = Exercises.byId(e.exerciseId)?.name ?: e.exerciseId
            val sets = e.sets.filter { it.reps > 0 }
            val per = if (e.perSide) "/side" else ""
            val setText = if (e.bodyweight || sets.all { it.weight <= 0.0 }) "bodyweight × " + sets.joinToString(", ") { "${it.reps}" } + per
            else sets.joinToString(", ") { "${formatMiles(it.weight)} lb × ${it.reps}" } + per
            appendLine("    · $name: $setText" + (e.rir?.let { " · $it in reserve" } ?: ""))
        }
    }
    appendLine()

    if (data.injuries.isNotEmpty()) {
        appendLine("INJURY MODE")
        for (inj in data.injuries) {
            val st = InjuryMode.ladderState(inj)
            fun date(i: Int) = dayFmt.format(Plan.start.plusDays(i.toLong()))
            appendLine("- ${inj.area.ifBlank { "Injury" }}: from ${date(inj.startDay)}" +
                (inj.endDay?.let { " to ${date(it - 1)} (back on the plan ${date(it)})" } ?: " · ON NOW"))
            appendLine("  · Phase: " + when (InjuryMode.phase(inj)) {
                InjuryPhase.REST -> "resting, ${InjuryMode.painFreeStreak(inj, Plan.indexOf(today))} pain-free days in a row (${InjuryMode.PAIN_FREE_DAYS} needed)"
                InjuryPhase.LADDER -> "return-to-run ladder since ${date(inj.ladderDay!!)}, level ${st.level} of ${InjuryMode.ladder.size - 1}" +
                    if (st.stepBacks > 0) ", stepped back ${st.stepBacks}×" else ""
                InjuryPhase.READY -> "ladder complete"
            })
            appendLine("  · Cleared to run by a doctor or PT: ${if (inj.cleared) "yes" else "not recorded"}" +
                if (inj.everTender) " · a tender spot on the bone was reported" else "")
            appendLine("  · Cross-training days: ${inj.crossDays.size} · walk-runs: ${inj.sessions.size}")
            inj.checks.sortedBy { it.dayIndex }.forEach { appendLine("  · ${date(it.dayIndex)}: ${InjuryMode.describe(it)}") }
        }
        appendLine()
    }

    val c = data.calf
    appendLine("CALF")
    appendLine(if (c.flagged) "- Guidance ON · ${c.side.label.lowercase()} calf · stage ${c.stage} (${c.currentStage.title})" else "- Guidance off")
    data.calfTests.sortedBy { it.dayIndex }.forEach { t ->
        appendLine("- Test ${dayFmt.format(Plan.days[t.dayIndex].date)}: ${CalfGuide.describe(t)}")
    }
    appendLine()

    appendLine("FOOD")
    val week = schedule.on(today)?.original?.week
    if (week != null) for ((w, label) in listOf(week to "This week", week + 1 to "Next week")) {
        val picks = data.prepPicks[w].orEmpty()
        appendLine("- $label: " + if (picks.isEmpty()) "default menu" else picks.joinToString(", ") { pk ->
            "${MealPrep.recipe(pk.recipeId)?.title ?: pk.recipeId} ×${pk.meals}"
        })
    }
    data.recipeEdits.filterValues { it.note.isNotBlank() }.forEach { (id, e) ->
        appendLine("- Note on ${MealPrep.recipe(id)?.title ?: id}: ${e.note}")
    }
    val days = data.mealDays.count { it <= Plan.indexOf(today) }
    if (days > 0) appendLine("- Days with every meal ticked (older versions): $days")
    if (data.weighIns.isNotEmpty()) {
        appendLine("- Weigh-ins: " + data.weighIns.sortedBy { it.dayIndex }.joinToString(", ") {
            "${dayFmt.format(Plan.days[it.dayIndex].date)} ${formatMiles(it.lb)} lb"
        })
        com.feidbo.marathon.core.LeanOut.trend(data.weighIns, Plan.indexOf(today))?.let { t ->
            appendLine("- Lean-out (target 1%/week): 7-day average ${com.feidbo.marathon.core.fmt("%.1f", t.avgLb)} lb" +
                (t.ratePct?.let { r -> ", " + com.feidbo.marathon.core.fmt("%.1f", r) + "% a week" } ?: "") +
                (data.settings.leanGoalLb?.let { g -> ", goal ${formatMiles(g)} lb" } ?: ""))
        }
    }
    appendLine()

    appendLine("NEXT 14 DAYS")
    for (sd in schedule.days.filter { it.date > today && it.date <= today.plusDays(14) }) {
        val d = sd.day
        appendLine("${dayFmt.format(d.date)} | ${d.text.replace(STRENGTH_NOTE, "").trim()}" + if (d.strength.isPlanned) " | + ${d.strength.short}" else "")
    }
}
