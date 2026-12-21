package com.feidbo.marathon.core

import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Getting lean enough for a visible six-pack alongside the marathon (your goal, Dec 19 2026).
 * Evidence: docs/evidence/nutrition.md (lean-out section). You weigh in daily on your scale and type the number in;
 * the app compares this week's average with last week's and steers you toward 1% a week.
 */
object LeanOut {
    /** The day you set the goal. */
    val START: java.time.LocalDate = java.time.LocalDate.of(2026, 12, 19)
    /** Your choice (Dec 19 2026): 1% of body weight a week, the top of the 0.5–1% range that keeps muscle (Helms 2014). */
    const val RATE_PCT = 1.0
    /** App default: within this many points of the target counts as on track (daily weights are noisy). */
    const val BAND = 0.25
    /**
     * Protein during weight loss in athletes: 1.6–2.4 g/kg, higher with a bigger deficit and harder training
     * (Hector & Phillips 2018). 2.2 is the app's pick from the upper part, because the deficit is at the top rate.
     */
    const val PROTEIN_G_PER_KG = 2.2
    /** App default: how much to change daily eating when the rate drifts out of the band. Not from a study. */
    const val KCAL_STEP = 200
    /** Weigh-ins needed in each 7-day window before a rate is shown (app default). */
    const val MIN_PER_WEEK = 3

    data class Trend(
        /** Average of the weigh-ins in the last 7 days, today included. */
        val avgLb: Double,
        val count: Int,
        /** Average of the 7 days before that, when there are enough weigh-ins. */
        val prevAvgLb: Double?,
        /** Percent of body weight lost per week (negative = gained), when both weeks have enough weigh-ins. */
        val ratePct: Double?,
    )

    enum class Status { NEED_DATA, SLOW, ON_TRACK, FAST, MAINTAIN, GOAL_REACHED }

    data class Advice(val status: Status, val text: String)

    private fun window(weighIns: List<WeighIn>, from: Int, to: Int): List<WeighIn> =
        weighIns.filter { it.dayIndex in from..to && it.lb > 0 }

    /** This week's average against last week's, ending on [todayIndex]. Null with no weigh-in in the last 7 days. */
    fun trend(weighIns: List<WeighIn>, todayIndex: Int): Trend? {
        val cur = window(weighIns, todayIndex - 6, todayIndex)
        if (cur.isEmpty()) return null
        val avg = cur.map { it.lb }.average()
        val prev = window(weighIns, todayIndex - 13, todayIndex - 7)
        val prevAvg = prev.takeIf { it.size >= MIN_PER_WEEK }?.map { it.lb }?.average()
        val rate = if (prevAvg != null && cur.size >= MIN_PER_WEEK) (prevAvg - avg) / prevAvg * 100 else null
        return Trend(avg, cur.size, prevAvg, rate)
    }

    /** Daily protein target in grams for a body weight in pounds, rounded to 5 g. */
    fun proteinTarget(lb: Double): Int = ((PROTEIN_G_PER_KG * lb / 2.2046) / 5).roundToInt() * 5

    /**
     * The floor: in a 49-trial meta-analysis, protein above about 1.6 g/kg a day added no more muscle with lifting
     * (Morton 2018; those trials weren't in a deficit, which is why the aim is higher).
     */
    const val PROTEIN_FLOOR_G_PER_KG = 1.6
    fun proteinFloor(lb: Double): Int = ((PROTEIN_FLOOR_G_PER_KG * lb / 2.2046) / 5).roundToInt() * 5

    /** A food and what it adds; amounts from USDA FoodData Central (FoodData.kt) and its portion weights. */
    data class FoodLine(val text: String, val proteinG: Int, val kcal: Int)

    private fun line(text: String, vararg grams: Pair<String, Double>): FoodLine {
        val m = grams.fold(Macros.ZERO) { acc, (id, g) -> acc + usdaFoods.getValue(id).let { f -> Macros(f.kcal, f.protein, f.carbs, f.fat) } * (g / 100) }
        return FoodLine(text, m.protein.roundToInt(), m.kcal.roundToInt())
    }

    /**
     * The Food tab's day already reaches the aim: the light breakfast (quiche muffins + protein yogurt) and two prepped
     * meals sized to about [MealPrep.MEAL_PROTEIN] g protein and [MealPrep.MEAL_KCAL] kcal each.
     */
    fun mealsProtein(): Int = (Nutrition.breakfast.macros.protein + 2 * MealPrep.MEAL_PROTEIN).roundToInt()
    fun mealsKcal(): Int = (Nutrition.breakfast.macros.kcal + 2 * MealPrep.MEAL_KCAL).roundToInt()

    // FoodData Central portion weights: granola ½ cup = 48 g (173892), blueberries 1 cup = 148 g (171711), honey 1 tbsp
    // = 21 g (169640), cheddar 1 slice = 1 oz = 28 g (173414), cottage cheese 1 cup = 226 g (172182), large egg 50 g
    // (173424), 1% milk 1 cup = 244 g (170872).
    /** Flavor, and what each costs. */
    val addOns: List<FoodLine> = listOf(
        line("¼ cup granola", "granola" to 24.0),
        line("½ cup blueberries", "blueberries" to 74.0),
        line("1 tbsp honey", "honey" to 21.0),
        line("1 oz cheddar (a slice)", "cheddar" to 28.0),
    )

    /** If a meal gets missed. */
    val backups: List<FoodLine> = listOf(
        line("a cup of 2% cottage cheese", "cottage" to 226.0),
        line("3 hard-boiled eggs", "egg" to 150.0),
        line("a cup of 1% milk", "milk" to 244.0),
    )

    /** Weeks to go from [fromLb] to [goalLb] at [RATE_PCT] a week; null if already there. */
    fun weeksToGoal(fromLb: Double, goalLb: Double): Int? =
        if (goalLb <= 0 || fromLb <= goalLb) null else ceil(ln(goalLb / fromLb) / ln(1 - RATE_PCT / 100)).toInt()

    /** No deficit in the taper or on race days (as the plan's nutrition rules already said, Nov 16 2026). */
    fun maintenanceDay(day: PlannedDay): Boolean =
        day.phase == Phase.TAPER || day.run == RunKind.HALF_RACE || day.run == RunKind.RACE

    fun advice(trend: Trend?, day: PlannedDay, goalLb: Double?): Advice {
        if (maintenanceDay(day)) {
            return Advice(Status.MAINTAIN,
                if (day.phase == Phase.TAPER) "Taper: eat at maintenance — no deficit until after the race, so you reach the " +
                    "start line fuelled."
                else "Race day: eat to fuel, no deficit today.")
        }
        if (trend != null && goalLb != null && trend.count >= MIN_PER_WEEK && trend.avgLb <= goalLb) {
            return Advice(Status.GOAL_REACHED,
                "Goal reached. Eat about $KCAL_STEP kcal a day more and hold your weight steady. Want leaner? Lower the goal in Settings.")
        }
        val rate = trend?.ratePct ?: return Advice(Status.NEED_DATA,
            "Weigh in every morning at the same time and type it here. The weekly rate shows once there are " +
                "$MIN_PER_WEEK weigh-ins in each of the last two weeks.")
        val r = fmt("%.1f", kotlin.math.abs(rate))
        return when {
            rate > RATE_PCT + BAND -> Advice(Status.FAST,
                "Losing $r% a week — faster than your 1% target. Eat about $KCAL_STEP kcal a day more: in a trial with elite " +
                    "athletes, the faster-losing group gave up the lean-mass gain the slower group made (Garthe 2011).")
            rate < RATE_PCT - BAND -> Advice(Status.SLOW,
                (if (rate < 0) "Up $r% this week" else "Losing $r% a week") + " — under your 1% target. Eat about " +
                    "$KCAL_STEP kcal a day less (for example, a smaller serving of rice, bread or oil).")
            else -> Advice(Status.ON_TRACK, "Losing $r% a week — on target. Keep eating as you are.")
        }
    }
}
