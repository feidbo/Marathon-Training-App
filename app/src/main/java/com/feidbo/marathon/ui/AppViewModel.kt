package com.feidbo.marathon.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.feidbo.marathon.core.Badge
import com.feidbo.marathon.core.CalfStatus
import com.feidbo.marathon.core.CalfTest
import com.feidbo.marathon.core.Cheers
import com.feidbo.marathon.core.DayLog
import com.feidbo.marathon.core.DayStatus
import com.feidbo.marathon.core.ExerciseLog
import com.feidbo.marathon.core.FootCheck
import com.feidbo.marathon.core.Injury
import com.feidbo.marathon.core.InjuryMode
import com.feidbo.marathon.core.WalkRunLog
import com.feidbo.marathon.core.Game
import com.feidbo.marathon.core.LevelInfo
import com.feidbo.marathon.core.MissReason
import com.feidbo.marathon.core.Paces
import com.feidbo.marathon.core.Plan
import com.feidbo.marathon.core.Progress
import com.feidbo.marathon.core.RunKind
import com.feidbo.marathon.core.RunLog
import com.feidbo.marathon.core.Schedule
import com.feidbo.marathon.core.ScheduledDay
import com.feidbo.marathon.core.Settings
import com.feidbo.marathon.core.Tip
import com.feidbo.marathon.core.completionStatus
import com.feidbo.marathon.core.computeProgress
import com.feidbo.marathon.core.formatMiles
import com.feidbo.marathon.core.missAdvice
import com.feidbo.marathon.core.personalRecords
import com.feidbo.marathon.core.runFeedback
import com.feidbo.marathon.core.shortDate
import com.feidbo.marathon.data.AppData
import com.feidbo.marathon.data.Store
import com.feidbo.marathon.data.StrengthDraft
import com.feidbo.marathon.timer.Timers
import com.feidbo.marathon.widget.TodayWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class UiState(
    val data: AppData,
    val today: LocalDate,
    val schedule: Schedule,
    val progress: Progress,
) {
    val logs: Map<Int, DayLog> get() = data.logs
    val settings: Settings get() = data.settings
}

/** What the reward screen shows after logging. */
data class Celebration(
    val kind: Kind,
    val title: String,
    val xp: Int,
    val levelUp: LevelInfo?,
    val newBadges: List<Badge>,
    val tips: List<Tip> = emptyList(),
    val advice: List<String> = emptyList(),
    val planChanges: List<String> = emptyList(),
    val prs: List<String> = emptyList(),
    val streak: Int = 0,
) {
    enum class Kind { DONE, PARTIAL, REST, MISSED }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val _state = MutableStateFlow(build(store.load(), LocalDate.now()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _celebration = MutableStateFlow<Celebration?>(null)
    val celebration: StateFlow<Celebration?> = _celebration.asStateFlow()

    /** A short "+5 XP" style message for small wins that don't deserve the full celebration. */
    private val _toast = MutableStateFlow<Toast?>(null)
    val toast: StateFlow<Toast?> = _toast.asStateFlow()

    data class Toast(val text: String, val id: Long = System.nanoTime())

    fun clearToast(t: Toast) {
        if (_toast.value?.id == t.id) _toast.value = null
    }

    private fun build(data: AppData, today: LocalDate): UiState {
        val schedule = data.schedule(today)
        return UiState(data, today, schedule, progressFor(data, schedule, today))
    }

    init {
        Timers.init(app)
    }

    // ---- In-progress strength sessions -------------------------------------------------------

    fun loadDraft(dayIndex: Int): StrengthDraft? = store.loadDraft()?.takeIf { it.dayIndex == dayIndex }
    fun saveDraft(draft: StrengthDraft) = store.saveDraft(draft)
    fun clearDraft() = store.clearDraft()

    // ---- Stretch timer ------------------------------------------------------------------------

    /** Ticks off the stretch for a day if it isn't already (used when the stretch timer runs out). */
    fun markStretchDone(dayIndex: Int) {
        if (dayIndex !in _state.value.data.stretchDays) toggleStretch(dayIndex)
    }

    /** Collects a stretch timer that finished, on screen or while the app was closed. */
    fun collectFinishedStretch() {
        Timers.consumeFinishedStretch(getApplication())?.let(::markStretchDone)
    }

    /** Re-reads the date (e.g. back in the foreground on a new day) and collects a finished stretch timer. */
    fun refreshDate() {
        collectFinishedStretch()
        val now = LocalDate.now()
        if (now != _state.value.today) {
            _state.value = build(_state.value.data, now)
            TodayWidget.updateAll(getApplication())
        }
    }

    private fun update(change: (AppData) -> AppData): Pair<UiState, UiState> {
        val before = _state.value
        val data = change(before.data)
        store.save(data)
        val after = build(data, before.today)
        _state.value = after
        TodayWidget.updateAll(getApplication())
        return before to after
    }

    fun dismissCelebration() {
        _celebration.value = null
    }

    fun saveWorkout(dayIndex: Int, run: RunLog?, strength: List<ExerciseLog>) {
        val sd = _state.value.schedule[dayIndex] ?: return
        val status = completionStatus(sd.day, run, strength)
        store.clearDraft()
        val draft = DayLog(dayIndex, status, run, strength, plannedMiles = sd.day.miles.takeIf { sd.day.run.isRun })
        val log = draft.copy(xp = Game.xpFor(sd.day, draft))
        val prs = personalRecords(dayIndex, strength, _state.value.logs).map { it.name }
        val (before, after) = update { d ->
            var settings = d.settings
            // The Mar 7 half sets marathon pace for the rest of the plan.
            val half = run?.raceTimeSec
            if (sd.day.run == RunKind.HALF_RACE && half != null && half in 80 * 60..200 * 60) {
                settings = settings.copy(halfTimeSec = half, marathonPaceSec = Paces.suggestedMpFromHalf(half))
            }
            d.copy(logs = d.logs + (dayIndex to log), settings = settings)
        }
        val tips = run?.let { runFeedback(sd.day, it, after.settings, after.schedule.longestInPrior30(sd.date)) }.orEmpty()
        val gained = after.progress.xp - before.progress.xp
        _celebration.value = Celebration(
            kind = if (status == DayStatus.DONE) Celebration.Kind.DONE else Celebration.Kind.PARTIAL,
            title = if (status == DayStatus.DONE) Cheers.forDone(dayIndex + log.xp) else "Good work getting out there! 👏",
            xp = gained,
            levelUp = levelUp(before, after),
            newBadges = newBadges(before, after),
            tips = tips,
            planChanges = planChanges(before, after),
            prs = prs,
            streak = after.progress.streak,
        )
    }

    fun markMissed(dayIndex: Int, reason: MissReason) {
        val sd = _state.value.schedule[dayIndex] ?: return
        if (store.loadDraft()?.dayIndex == dayIndex) store.clearDraft()
        val draft = DayLog(dayIndex, DayStatus.MISSED, missReason = reason)
        val log = draft.copy(xp = Game.xpFor(sd.day, draft))
        val (before, after) = update { it.copy(logs = it.logs + (dayIndex to log)) }
        _celebration.value = Celebration(
            kind = Celebration.Kind.MISSED,
            title = Cheers.forMissed(dayIndex),
            xp = after.progress.xp - before.progress.xp,
            levelUp = null,
            newBadges = newBadges(before, after),
            advice = missAdvice(reason),
            planChanges = planChanges(before, after).ifEmpty {
                listOf("No change to your plan needed — just carry on with the next workout.")
            },
        )
    }

    /** Marks every unlogged training day before today as missed (for catching up after time away). */
    fun markUnloggedMissed(reason: MissReason) {
        val s = _state.value
        val missing = s.schedule.days.filter { it.day.isTrainingDay && it.date < s.today && it.index !in s.logs }
        if (missing.isEmpty()) return
        val (before, after) = update { d ->
            d.copy(logs = d.logs + missing.associate { it.index to DayLog(it.index, DayStatus.MISSED, missReason = reason, xp = 2) })
        }
        _celebration.value = Celebration(
            kind = Celebration.Kind.MISSED,
            title = "Welcome back! 👋",
            xp = after.progress.xp - before.progress.xp,
            levelUp = null,
            newBadges = emptyList(),
            advice = missAdvice(reason),
            planChanges = planChanges(before, after).ifEmpty { listOf("No change to your plan needed — pick up with today's workout.") },
        )
    }

    /** Moves a day's strength session to tomorrow (or back), and re-scores any day already logged. */
    fun moveStrength(from: Int, back: Boolean = false) {
        update { d ->
            val moves = if (back) d.strengthMoves - from else d.strengthMoves + (from to from + 1)
            val plan = Plan.withStrengthMoves(moves, Plan.effectiveSwaps(d.settings, d.daySwaps, moves))
            val logs = d.logs.toMutableMap()
            for (i in listOf(from, from + 1)) {
                val log = logs[i] ?: continue
                if (log.status == DayStatus.MISSED) continue
                val day = plan[i]
                val status = completionStatus(day, log.run, log.strength)
                val rescored = log.copy(status = status)
                logs[i] = rescored.copy(xp = Game.xpFor(day, rescored))
            }
            d.copy(strengthMoves = moves, logs = logs)
        }
    }

    /**
     * Swaps a day's whole workout with the rest day after it (or back). Swapping back an automatic move off a day
     * you can't train marks that day as free after all.
     */
    fun swapDay(from: Int, back: Boolean = false) {
        update { d0 ->
            val auto = back && from in Plan.blockedSwaps(d0.settings, d0.daySwaps, d0.strengthMoves)
            val d = if (auto) d0.copy(settings = d0.settings.copy(freeDays = d0.settings.freeDays + from)) else d0
            val swaps = when { auto -> d.daySwaps; back -> d.daySwaps - from; else -> d.daySwaps + from }
            val plan = Plan.withStrengthMoves(d.strengthMoves, Plan.effectiveSwaps(d.settings, swaps, d.strengthMoves))
            val logs = d.logs.toMutableMap()
            for (i in listOf(from, from + 1)) {
                val log = logs[i] ?: continue
                if (log.status == DayStatus.MISSED) continue
                val rescored = log.copy(status = completionStatus(plan[i], log.run, log.strength))
                logs[i] = rescored.copy(xp = Game.xpFor(plan[i], rescored))
            }
            d.copy(daySwaps = swaps, logs = logs)
        }
    }

    fun clearLog(dayIndex: Int) {
        update { it.copy(logs = it.logs - dayIndex) }
    }

    fun toggleStretch(dayIndex: Int) {
        val sd = _state.value.schedule[dayIndex] ?: return
        val wasDone = dayIndex in _state.value.data.stretchDays
        // Ticking it off by hand ends a stretch timer that's still running for that day.
        if (!wasDone && Timers.stretch.value?.dayIndex == dayIndex) Timers.stopStretch(getApplication())
        val (before, after) = update { d ->
            d.copy(stretchDays = if (wasDone) d.stretchDays - dayIndex else d.stretchDays + dayIndex)
        }
        if (!wasDone) {
            val gained = after.progress.xp - before.progress.xp
            val perfect = after.progress.perfectDays > before.progress.perfectDays
            val badges = newBadges(before, after)
            val levelUp = levelUp(before, after)
            // Small wins get a toast; rest days and milestones get the full celebration.
            if (!sd.day.isTrainingDay || badges.isNotEmpty() || levelUp != null) {
                _celebration.value = Celebration(
                    kind = Celebration.Kind.REST,
                    title = if (perfect) "Perfect day! ✨" else Cheers.forRest(dayIndex),
                    xp = gained,
                    levelUp = levelUp,
                    newBadges = badges,
                    streak = after.progress.streak,
                )
            } else {
                _toast.value = Toast(if (perfect) "✨ Perfect day! +$gained XP" else "🧘 Yoga done · +$gained XP")
            }
        }
    }

    // ---- Calf guidance (docs/decisions.md §4) -------------------------------------------------

    fun setCalf(status: CalfStatus) {
        update { it.copy(calf = status) }
    }

    fun addCalfTest(test: CalfTest) {
        val (before, after) = update { d -> d.copy(calfTests = d.calfTests.filter { it.dayIndex != test.dayIndex } + test) }
        celebrateBadges(before, after, "Calf test saved 🦵")
    }

    fun toggleCalfDay(dayIndex: Int) {
        val wasDone = dayIndex in _state.value.data.calfDays
        val (before, after) = update { d -> d.copy(calfDays = if (wasDone) d.calfDays - dayIndex else d.calfDays + dayIndex) }
        if (!wasDone) celebrateBadges(before, after, null) ?: run {
            _toast.value = Toast("🦵 Calf work done · +${after.progress.xp - before.progress.xp} XP")
        }
    }

    // ---- Injury mode (Injury.kt) ---------------------------------------------------------------------

    private fun updateInjury(change: (Injury) -> Injury): Pair<UiState, UiState>? {
        val current = _state.value.data.activeInjury ?: return null
        return update { d -> d.copy(injuries = d.injuries.dropLast(1) + change(current)) }
    }

    fun startInjury(area: String) {
        if (_state.value.data.activeInjury != null) return
        val day = Plan.indexOf(_state.value.today)
        update { d -> d.copy(injuries = d.injuries + Injury(startDay = day, area = area.trim())) }
        _toast.value = Toast("🦶 Injury mode on. Running is paused.")
    }

    fun saveFootCheck(check: FootCheck) {
        val (before, after) = updateInjury { i -> i.copy(checks = i.checks.filter { it.dayIndex != check.dayIndex } + check) } ?: return
        val inj = after.data.activeInjury ?: return
        val streak = InjuryMode.painFreeStreak(inj, check.dayIndex)
        celebrateBadges(before, after, null) ?: run {
            _toast.value = Toast(when {
                !check.painFree -> "Saved. No running while it hurts."
                inj.ladderDay == null -> "Saved · $streak of ${InjuryMode.PAIN_FREE_DAYS} pain-free days"
                else -> "Saved · pain-free ✓"
            })
        }
    }

    fun startLadder(cleared: Boolean) {
        val day = Plan.indexOf(_state.value.today)
        updateInjury { it.copy(ladderDay = day, cleared = it.cleared || cleared) }
    }

    fun setInjuryCleared(cleared: Boolean) {
        updateInjury { it.copy(cleared = cleared) }
    }

    fun logWalkRun(dayIndex: Int, painFree: Boolean, miles: Double?) {
        val inj = _state.value.data.activeInjury ?: return
        val level = InjuryMode.ladderState(inj).level.coerceAtMost(InjuryMode.ladder.size - 1)
        val (before, after) = updateInjury { i ->
            i.copy(sessions = i.sessions.filter { it.dayIndex != dayIndex } + WalkRunLog(dayIndex, level, painFree, miles))
        } ?: return
        celebrateBadges(before, after, null) ?: run {
            _toast.value = Toast(if (painFree) "🏃 Walk-run done · +${after.progress.xp - before.progress.xp} XP"
            else "Logged. Rest from running until it's pain-free.")
        }
    }

    fun undoWalkRun(dayIndex: Int) {
        updateInjury { i -> i.copy(sessions = i.sessions.filter { it.dayIndex != dayIndex }) }
    }

    fun toggleCrossTrain(dayIndex: Int) {
        val inj = _state.value.data.activeInjury ?: return
        val wasDone = dayIndex in inj.crossDays
        val (before, after) = updateInjury { i -> i.copy(crossDays = if (wasDone) i.crossDays - dayIndex else i.crossDays + dayIndex) } ?: return
        if (!wasDone) celebrateBadges(before, after, null) ?: run {
            _toast.value = Toast("🚴 Cross-training done · +${after.progress.xp - before.progress.xp} XP")
        }
    }

    /** Back to the plan: from tomorrow if you already did something for injury mode today, else from today. */
    fun endInjury() {
        val s = _state.value
        val inj = s.data.activeInjury ?: return
        val today = Plan.indexOf(s.today)
        val usedToday = inj.sessionOn(today) != null || today in inj.crossDays
        val end = maxOf(inj.startDay, if (usedToday) today + 1 else today)
        val (before, after) = updateInjury { it.copy(endDay = end) } ?: return
        _celebration.value = Celebration(
            kind = Celebration.Kind.REST,
            title = "Back to the plan 🦶✅",
            xp = after.progress.xp - before.progress.xp,
            levelUp = null,
            newBadges = newBadges(before, after),
            planChanges = planChanges(before, after),
        )
    }

    /** Shows the full celebration when a log earned a badge or level; returns null when there was nothing to show. */
    private fun celebrateBadges(before: UiState, after: UiState, title: String?): Unit? {
        val badges = newBadges(before, after)
        val levelUp = levelUp(before, after)
        if (badges.isEmpty() && levelUp == null) return null
        _celebration.value = Celebration(
            kind = Celebration.Kind.REST,
            title = title ?: "Nice work! 🦵",
            xp = after.progress.xp - before.progress.xp,
            levelUp = levelUp,
            newBadges = badges,
            streak = after.progress.streak,
        )
        return Unit
    }

    // ---- Meal plan (docs/evidence/nutrition.md) ------------------------------------------------

    fun setNutrition(profile: com.feidbo.marathon.core.NutritionProfile) {
        update { it.copy(nutrition = profile) }
    }

    fun toggleMeal(dayIndex: Int, key: String) {
        val (before, after) = update { d ->
            val cur = d.mealChecks[dayIndex].orEmpty()
            d.copy(mealChecks = d.mealChecks + (dayIndex to if (key in cur) cur - key else cur + key))
        }
        if (dayIndex in after.data.mealDays && dayIndex !in before.data.mealDays) {
            celebrateBadges(before, after, "Meal Prepper! 🥗") ?: run {
                _toast.value = Toast("🥗 All meals ticked · +${after.progress.xp - before.progress.xp} XP")
            }
        }
    }

    fun toggleShopItem(week: Int, foodId: String) {
        update { d ->
            val cur = d.shopChecks[week].orEmpty()
            d.copy(shopChecks = d.shopChecks + (week to if (foodId in cur) cur - foodId else cur + foodId))
        }
    }

    // ---- Meal prep: recipes swiped in, your recipe edits, prep-day cooking ----------------------

    /** Adds a recipe to [week]'s prep; the week's 14 lunches and dinners are shared out evenly again. */
    fun addPick(week: Int, recipeId: String): Boolean {
        val cur = _state.value.data.prepPicks[week].orEmpty()
        val next = com.feidbo.marathon.core.MealPrep.add(cur, recipeId)
        if (next == cur) return false
        update { d -> d.copy(prepPicks = d.prepPicks + (week to next)) }
        return true
    }

    fun removePick(week: Int, recipeId: String) {
        update { d ->
            val next = com.feidbo.marathon.core.MealPrep.remove(d.prepPicks[week].orEmpty(), recipeId)
            d.copy(prepPicks = if (next.isEmpty()) d.prepPicks - week else d.prepPicks + (week to next))
        }
    }

    fun adjustPick(week: Int, recipeId: String, delta: Int) {
        update { d -> d.copy(prepPicks = d.prepPicks + (week to com.feidbo.marathon.core.MealPrep.adjust(d.prepPicks[week].orEmpty(), recipeId, delta))) }
    }

    /** Saves your ingredient changes and notes for a recipe (an empty edit goes back to the published version). */
    fun saveRecipeEdit(recipeId: String, edit: com.feidbo.marathon.core.RecipeEdit) {
        update { d -> d.copy(recipeEdits = if (edit.isEmpty) d.recipeEdits - recipeId else d.recipeEdits + (recipeId to edit)) }
    }

    fun toggleCooked(week: Int, recipeId: String) {
        update { d ->
            val cur = d.cookChecks[week].orEmpty()
            d.copy(cookChecks = d.cookChecks + (week to if (recipeId in cur) cur - recipeId else cur + recipeId))
        }
    }

    /** Saves the weigh-in and uses it as the weight the targets are worked out from. */
    fun addWeighIn(dayIndex: Int, lb: Double) {
        update { d ->
            d.copy(
                weighIns = d.weighIns.filter { it.dayIndex != dayIndex } + com.feidbo.marathon.core.WeighIn(dayIndex, lb),
                nutrition = d.nutrition.copy(weightLb = lb),
            )
        }
    }

    fun clearWeighIn(dayIndex: Int) {
        update { d -> d.copy(weighIns = d.weighIns.filter { it.dayIndex != dayIndex }) }
    }

    // ---- Sharing (Settings → Share my progress) -------------------------------------------------

    /** A readable report of everything logged so far, for a plan check-in. */
    fun progressReport(appVersion: String): String {
        val s = _state.value
        return com.feidbo.marathon.data.progressReport(s.data, s.schedule, s.progress, s.today, appVersion)
    }

    /** The complete save file, exactly as stored on the phone. */
    fun rawData(): String = Store.encode(_state.value.data).toString(1)

    fun markWhatsNewSeen() {
        if (_state.value.data.whatsNewSeen < WHATS_NEW_VERSION) update { it.copy(whatsNewSeen = WHATS_NEW_VERSION) }
    }

    fun updateSettings(settings: Settings) {
        update { d ->
            val (s, swaps) = Plan.keepPastSwaps(d.settings, settings, d.daySwaps, d.strengthMoves, Plan.indexOf(_state.value.today))
            d.copy(settings = s, daySwaps = swaps)
        }
    }

    fun finishOnboarding(preplanLongest: Double) {
        update { it.copy(onboarded = true, whatsNewSeen = WHATS_NEW_VERSION, settings = it.settings.copy(preplanLongestMiles = preplanLongest)) }
    }

    fun resetAll() {
        update { AppData(onboarded = true, whatsNewSeen = it.whatsNewSeen, settings = Settings(preplanLongestMiles = it.settings.preplanLongestMiles)) }
    }

    private fun levelUp(before: UiState, after: UiState): LevelInfo? =
        after.progress.level.takeIf { it.level > before.progress.level.level }

    private fun newBadges(before: UiState, after: UiState): List<Badge> =
        (after.progress.badges - before.progress.badges).map { Game.badge(it) }

    /** Plain-language list of upcoming days whose workout changed because of this log. */
    private fun planChanges(before: UiState, after: UiState): List<String> {
        val changes = mutableListOf<String>()
        changes += after.schedule.notices.filter { it !in before.schedule.notices }
        val changedDays = after.schedule.days.filter { sd ->
            sd.date >= after.today && sd.day.run.isRun &&
                before.schedule[sd.index]?.day?.let { it.miles != sd.day.miles || it.text != sd.day.text } == true
        }
        changedDays.take(6).forEach { sd: ScheduledDay ->
            val old = before.schedule[sd.index]!!.day
            changes += "${shortDate(sd.date)}: ${formatMiles(old.miles)} → ${formatMiles(sd.day.miles)} mi"
        }
        if (changedDays.size > 6) changes += "…and ${changedDays.size - 6} more days. See Coming up."
        return changes
    }

    companion object {
        val planRange = Plan.start..Plan.raceDay

        /** Progress from everything logged (also used by the widget). */
        fun progressFor(data: AppData, schedule: Schedule, today: LocalDate): Progress = computeProgress(
            schedule, data.logs, data.stretchDays, today, data.settings.marathonPaceSec,
            calfDays = data.calfDays, calfTests = data.calfTests, easyHrCap = data.settings.easyHrCap,
            mealDays = data.mealDays, recoveryDays = data.recoveryDays,
        )
    }
}
