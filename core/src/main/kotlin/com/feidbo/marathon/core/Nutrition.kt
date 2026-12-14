package com.feidbo.marathon.core

import kotlin.math.roundToInt

/**
 * Meal plan for losing fat slowly while training (evidence in docs/evidence/nutrition.md).
 * Everything here is an estimate, not a dietitian's plan: energy needs come from an equation plus an
 * assumed activity factor, and are meant to be corrected from the weekly weigh-in.
 */
data class Food(val id: String, val fdcId: Int, val usdaName: String, val kcal: Double, val protein: Double, val carbs: Double, val fat: Double)

data class Macros(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(k: Double) = Macros(kcal * k, protein * k, carbs * k, fat * k)
    companion object { val ZERO = Macros(0.0, 0.0, 0.0, 0.0) }
}

/** Grocery departments, in the order most shops are walked; spices, oils and sauces last (most are already at home). */
enum class Dept(val title: String) {
    PRODUCE("Produce"), MEAT("Meat"), DAIRY("Dairy & eggs"), FROZEN("Frozen"), BAKERY("Bakery"), PANTRY("Pantry & canned"),
    SPICES("Spices, oils & sauces"),
}

private val deptOf: Map<String, Dept> = mapOf(
    "banana" to Dept.PRODUCE, "apple" to Dept.PRODUCE, "spinach" to Dept.PRODUCE, "potato" to Dept.PRODUCE, "sweet_potato" to Dept.PRODUCE,
    "chicken" to Dept.MEAT, "chicken_raw" to Dept.MEAT, "turkey" to Dept.MEAT, "beef" to Dept.MEAT,
    "beef_raw" to Dept.MEAT, "turkey_raw" to Dept.MEAT, "chicken_roasted" to Dept.MEAT, "turkey_roasted" to Dept.MEAT,
    "yogurt" to Dept.DAIRY, "milk" to Dept.DAIRY, "egg" to Dept.DAIRY, "cottage" to Dept.DAIRY,
    "broccoli" to Dept.FROZEN, "blueberries" to Dept.FROZEN,
    "bread" to Dept.BAKERY, "bagel" to Dept.BAKERY,
    "whey" to Dept.PANTRY, "rice" to Dept.PANTRY, "honey" to Dept.PANTRY,
)

/**
 * A plain food added to a meal (not part of a recipe), with USDA values. [label] is what to buy; [hint] a household
 * measure. For the shopping list, [unitGrams]/[unitName] turn grams into countable units (e.g. 118 g = 1 banana).
 */
data class Ingredient(
    val foodId: String,
    val grams: Int,
    val label: String,
    val hint: String = "",
    val unitGrams: Int? = null,
    val unitName: String = "",
) {
    val food: Food get() = usdaFoods.getValue(foodId)
    val dept: Dept get() = deptOf[foodId] ?: Dept.PANTRY
    val macros: Macros get() = Macros(food.kcal * grams / 100, food.protein * grams / 100, food.carbs * grams / 100, food.fat * grams / 100)
}

/** Three meals a day, no snacks (user request, Nov 2026). Fuel servings are extras, not a slot. */
enum class MealSlot(val title: String, val emoji: String) {
    BREAKFAST("Breakfast", "🥣"), LUNCH("Lunch", "🍱"), DINNER("Dinner", "🍽️")
}

/** One line of a published recipe, plus what it means for the shopping list ([dept] null = not bought, e.g. water). */
data class RecipeIngredient(val line: String, val amount: Double?, val unit: String, val item: String, val dept: Dept?) {
    /** The recipe's own section headings ("FILLING", "TOPPING"). */
    val isHeading: Boolean get() = amount == null && dept == null && item.isEmpty() && line.isNotEmpty() && line == line.uppercase()
}

/** Where a recipe comes from: kitchen-tested recipe sites run by university Extension services. */
enum class RecipeSource(val title: String, val publisher: String, val university: String) {
    FOOD_HERO("Food Hero", "Oregon State University Extension Service", "Oregon State University"),
    SPEND_SMART("Spend Smart. Eat Smart.", "Iowa State University Extension and Outreach", "Iowa State University"),
}

/** A recipe exactly as published by its [source], nutrition from its label. */
data class Recipe(
    val id: String,
    val title: String,
    val url: String,
    val makes: String,
    val prep: String,
    val cook: String,
    val servings: Int,
    val servingSize: String,
    /** Group on the recipe deck: Tex-Mex & Latin, Asian-style, Roasted & baked, Pasta & comfort, Soups (or Breakfast). */
    val style: String,
    /** Why a meal of this comes with rice — the recipe's own serving note, or the app's addition. Null: no rice. */
    val sideNote: String?,
    val perServing: Macros,
    val ingredients: List<RecipeIngredient>,
    val steps: List<String>,
    val notes: List<String>,
    val source: RecipeSource = RecipeSource.FOOD_HERO,
    /** The plan week the recipe joins the swipe deck (0: from the start). */
    val deckWeek: Int = 0,
    /** A meal's servings are counted in steps of this: ½ for food measured in cups, 1 for burritos, buns, pieces. */
    val portionStep: Double = 1.0,
)

data class Meal(
    val id: String,
    /** Null for a fuel serving, which isn't one of the day's meals. */
    val slot: MealSlot?,
    val name: String,
    /** Plain foods eaten with it (or the whole meal, when there's no recipe). */
    val items: List<Ingredient>,
    /** Short how-to-serve line (for a recipe meal: what goes with it). */
    val prep: String,
    /** What to order or grab when travelling. */
    val away: String,
    val recipeId: String? = null,
    /** How many of the recipe's label servings make one meal. */
    val recipeServings: Double = 0.0,
) {
    val recipe: Recipe? get() = recipeId?.let { allRecipes.getValue(it) }
    val macros: Macros get() = items.fold(recipe?.perServing?.times(recipeServings) ?: Macros.ZERO) { acc, i -> acc + i.macros }
}

data class NutritionProfile(
    val enabled: Boolean = false,
    val weightLb: Double = 184.0,
    val heightIn: Double = 72.0,
    val age: Int = 33,
    val male: Boolean = true,
    val bodyFatPct: Double = 21.0,
    /** Daily living outside training, as a multiple of resting energy. An assumption (no source). */
    val activityFactor: Double = 1.4,
    /** Energy deficit on cutting days, percent of maintenance. */
    val deficitPct: Int = 18,
) {
    val weightKg: Double get() = weightLb / 2.2046
    val fatFreeKg: Double get() = weightKg * (1 - bodyFatPct / 100)
}

data class WeighIn(val dayIndex: Int, val lb: Double)

data class DayTarget(
    val maintenanceKcal: Int,
    val kcal: Int,
    val deficit: Boolean,
    val proteinG: Int,
    /** Extra carbohydrate servings (about 250 kcal each) on top of the three meals. */
    val fuelServings: Int,
    /** (Energy eaten − running energy) ÷ fat-free mass, kcal per kg. Below 30 is the research warning line. */
    val energyAvailability: Double,
    val note: String,
)

/** One line of the shopping list; [forRecipes] names the recipes that need it (empty for plain foods). */
data class ShopItem(
    val key: String,
    val label: String,
    val amount: String,
    val dept: Dept,
    val forRecipes: List<String> = emptyList(),
    /** A buying hint shown under the item. */
    val note: String = "",
)

/** One cooking session's worth of a recipe: [batches] times the published recipe, for [meals] meals of [portion]. */
data class PrepBatch(val recipe: Recipe, val batches: Double, val meals: Int, val portion: Portion?)

object Nutrition {
    /** Net cost of running above rest: about 0.87 kcal per kg per km (Brueckner 1991, at ~5 kcal per litre O2). */
    const val RUN_KCAL_PER_KG_KM = 0.87
    const val KM_PER_MILE = 1.609
    /** Lab threshold below which hormones were disrupted (Cupka 2023, citing Loucks). */
    const val LOW_ENERGY_AVAILABILITY = 30.0
    /** Protein while losing weight: 1.6–2.4 g/kg (Hector 2018); the plan uses the middle. */
    const val PROTEIN_G_PER_KG = 2.0
    /** Slow loss kept muscle better than fast: 0.7% vs 1.4% of body weight a week (Garthe 2011). */
    const val MAX_LOSS_PCT_PER_WEEK = 1.0
    const val FUEL_KCAL = 250

    /** Mifflin-St Jeor resting energy, the most reliable of the common equations (Frankenfield 2005). */
    fun restingKcal(p: NutritionProfile): Double =
        10 * p.weightKg + 6.25 * p.heightIn * 2.54 - 5 * p.age + if (p.male) 5 else -161

    fun runKcal(p: NutritionProfile, miles: Double): Double = RUN_KCAL_PER_KG_KM * p.weightKg * KM_PER_MILE * miles

    fun maintenanceKcal(p: NutritionProfile, miles: Double): Double = restingKcal(p) * p.activityFactor + runKcal(p, miles)

    /** No deficit in the taper, or on the half-marathon and race days. */
    fun cuttingDay(day: PlannedDay): Boolean =
        day.phase != Phase.TAPER && day.run != RunKind.HALF_RACE && day.run != RunKind.RACE

    private fun ing(id: String, grams: Int, label: String, hint: String = "", unitGrams: Int? = null, unitName: String = "") =
        Ingredient(id, grams, label, hint, unitGrams, unitName)

    /** The light breakfast (user request, Nov 2026), the same every day; lunch and dinner come from [MealPrep]. */
    val breakfast: Meal by lazy { breakfastMeal("b_quiche") }

    /** 2 quiche muffins and Greek yogurt with a scoop of protein powder. */
    private fun breakfastMeal(id: String) = Meal(id, MealSlot.BREAKFAST, "Veggie quiche muffins + protein yogurt", listOf(
        ing("yogurt", 200, "Plain nonfat Greek yogurt"),
        ing("whey", 30, "Whey protein isolate powder", "1 scoop (30 g); app uses USDA's 17 g protein — your tub's label may say more",
            unitGrams = 30, unitName = "scoops"),
    ), "2 muffins, and a tub of Greek yogurt with the scoop of protein powder stirred in.",
        "Hotel: an omelette or two eggs, plus a Greek yogurt.",
        recipeId = "veggie-quiche-muffins", recipeServings = 2.0)

    /** One "fuel serving" is any one of these: about 250 kcal, almost all carbohydrate. */
    val fuelOptions: List<Meal> = listOf(
        Meal("f_bagel", null, "1 plain bagel", listOf(ing("bagel", 99, "Plain bagels", "1 bagel", unitGrams = 99, unitName = "bagels")), "", ""),
        Meal("f_rice", null, "1¼ cups cooked rice (add to lunch or dinner)", listOf(ing("rice", 198, "White rice (cooked)", unitGrams = 158, unitName = "cups cooked")), "", ""),
        Meal("f_banana", null, "2 bananas with a little honey", listOf(ing("banana", 236, "Banana", "2 medium", unitGrams = 118, unitName = "bananas"), ing("honey", 14, "Honey", "2 tsp", unitGrams = 7, unitName = "tsp")), "", ""),
        Meal("f_toast", null, "2 slices of toast with honey", listOf(ing("bread", 64, "Whole-wheat bread", "2 slices", unitGrams = 32, unitName = "slices"), ing("honey", 21, "Honey", "1 tbsp", unitGrams = 7, unitName = "tsp")), "", ""),
    )

    const val PREP_STORAGE = "The recipes say: refrigerate leftovers within 2 hours. They don't say how long food keeps or " +
        "give freezing steps. For a whole week from one cook, a common approach is Monday–Wednesday portions in the fridge " +
        "and Thursday–Sunday in the freezer, thawed in the fridge the night before — that's general food-safety practice, " +
        "not from the recipes or a source checked for this app."

    /** When to eat (docs/evidence/nutrition.md, T1–T5). */
    val timing: List<Pair<String, String>> = listOf(
        "The clock matters far less than the total" to "Meal timing and frequency \"appear to have little effect on fat loss or " +
            "lean mass retention\" (Helms 2014); a meta-analysis found no reliable benefit from more frequent meals " +
            "(Schoenfeld 2015). Hitting the day's calories and protein is what does the cutting.",
        "Protein in every meal" to "The position stand suggests 20–40 g per meal, every 3–4 hours (Jäger 2017). With three " +
            "meals and no snacks yours are bigger (about 50–80 g) and further apart; that's fine for fat loss, since " +
            "timing and frequency appear to have little effect on it (Helms 2014).",
        "Carbs around your run" to "Eat your fuel servings in the hours before the run and straight after it. On runs over " +
            "an hour take 30–60 g of carbohydrate per hour, and have a protein meal within 2 hours of finishing (Vitale 2019).",
        "Fasted morning runs don't burn more fat" to "Fat loss was the same fasted or fed in a 4-week trial on a calorie " +
            "deficit (Schoenfeld 2014; 20 women). Run fasted only if you prefer it, and only for short easy runs.",
        "An eating window is optional" to "Eating within a set daily window lost about 1.5 kg more fat than the same calories " +
            "without a window in a 2026 meta-analysis — but it also lost 0.4 kg more lean mass, and the trials were in " +
            "overweight non-athletes. Not built into this plan.",
    )

    /** Today's target with that week's default menu (no recipes chosen). */
    fun target(p: NutritionProfile, day: PlannedDay): DayTarget = target(p, day, MealPrep.menu(day.week, null))

    /** Today's target given the week's menu: fuel servings fill what the day's three meals leave. */
    fun target(p: NutritionProfile, day: PlannedDay, menu: WeekMenu): DayTarget {
        val baseKcal = menu.baseKcal(day.date.dayOfWeek)
        val miles = if (day.run.isRun) day.miles else 0.0
        val maintenance = maintenanceKcal(p, miles)
        val deficit = cuttingDay(day)
        val kcal = if (deficit) maintenance * (1 - p.deficitPct / 100.0) else maintenance
        val fuel = ((kcal - baseKcal) / FUEL_KCAL).roundToInt().coerceAtLeast(0)
        val ea = (kcal - runKcal(p, miles)) / p.fatFreeKg
        val note = when {
            !deficit && day.phase == Phase.TAPER -> "Taper: eat at maintenance so you reach the start line fuelled."
            !deficit -> "Race day: no deficit. Fuel the race."
            ea < LOW_ENERGY_AVAILABILITY -> "Today's target is under the low-energy warning line (30 kcal per kg of lean mass). " +
                "If you feel flat, cold, or your running suffers, add a fuel serving."
            else -> "Cutting day: about ${p.deficitPct}% under maintenance."
        }
        return DayTarget(maintenance.roundToInt(), kcal.roundToInt(), deficit, proteinTarget(p), fuel, ea, note)
    }

    fun proteinTarget(p: NutritionProfile): Int = ((PROTEIN_G_PER_KG * p.weightKg) / 5).roundToInt() * 5

    /** Percent of body weight lost per week between the latest weigh-in and the last one at least 6 days before it. */
    fun weeklyLossPct(weighIns: List<WeighIn>): Double? {
        val sorted = weighIns.sortedBy { it.dayIndex }
        val last = sorted.lastOrNull() ?: return null
        val prev = sorted.lastOrNull { last.dayIndex - it.dayIndex >= 6 } ?: return null
        val weeks = (last.dayIndex - prev.dayIndex) / 7.0
        return (prev.lb - last.lb) / prev.lb * 100 / weeks
    }

    fun weighInAdvice(weighIns: List<WeighIn>): String? {
        val rate = weeklyLossPct(weighIns) ?: return null
        val r = fmt("%.1f", kotlin.math.abs(rate))
        return when {
            rate > MAX_LOSS_PCT_PER_WEEK -> "You're losing about $r% of your weight a week — faster than the 0.7% that kept muscle in " +
                "athletes (Garthe 2011). Add a fuel serving every day."
            rate < 0.0 -> "Up about $r% a week. One weigh-in is noisy (water, salt, a long run); if it holds for two weeks, the " +
                "activity estimate is too high — lower it in the Food settings."
            rate < 0.2 -> "About level ($r% a week). If it stays level for two weeks, lower the activity estimate in the Food settings."
            else -> "Losing about $r% a week — on track."
        }
    }
}

/** "1.2 kg / 2 lb 10 oz" style amounts for the shopping list. */
fun shopAmount(grams: Int): String {
    val lb = grams / 453.59
    val metric = if (grams >= 1000) fmt("%.1f kg", grams / 1000.0) else "$grams g"
    val us = if (lb >= 1) fmt("%.1f lb", lb) else fmt("%.0f oz", grams / 28.35)
    return "$metric · $us"
}

/** 2.5 → "2½", 0.25 → "¼", 1.125 → "1⅛": nearest eighth, as recipes write it. */
fun amountText(x: Double): String {
    val eighths = kotlin.math.round(x * 8).toInt()
    val whole = eighths / 8
    val frac = when (eighths % 8) { 1 -> "⅛"; 2 -> "¼"; 3 -> "⅜"; 4 -> "½"; 5 -> "⅝"; 6 -> "¾"; 7 -> "⅞"; else -> "" }
    return if (whole == 0 && frac.isNotEmpty()) frac else "$whole$frac"
}

/** "2¼ lb", "3 cups", "1½ Tbsp", "2 cans (15 oz)", "3 cups chopped", "8" (a count). */
fun unitAmount(x: Double, unit: String): String {
    val n = amountText(x)
    if (unit.isEmpty()) return n
    val first = unit.substringBefore(' ')
    val rest = unit.removePrefix(first)
    val plural = mapOf("cup" to "cups", "clove" to "cloves", "head" to "heads", "can" to "cans", "stalk" to "stalks",
        "slice" to "slices", "package" to "packages", "jar" to "jars", "breast" to "breasts", "thigh" to "thighs", "leaf" to "leaves")
    val single = plural.entries.associate { (k, v) -> v to k }
    val word = when {
        x > 1.0 -> plural[first] ?: first
        else -> single[first] ?: first
    }
    return "$n $word$rest"
}
