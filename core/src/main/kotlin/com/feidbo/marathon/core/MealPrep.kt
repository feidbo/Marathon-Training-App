package com.feidbo.marathon.core

import java.time.DayOfWeek
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** One recipe chosen for a week's prep, and how many of that week's 14 lunches and dinners it covers. */
data class PrepPick(val recipeId: String, val meals: Int)

/** Your change to one published ingredient line: a new amount, unit or item, or left out. */
data class IngredientEdit(val amount: Double?, val unit: String, val item: String, val removed: Boolean = false)

/** Your saved changes to a recipe: kept, and used every time you cook it again. */
data class RecipeEdit(
    /** Published line index → your version of it. */
    val lines: Map<Int, IngredientEdit> = emptyMap(),
    /** Ingredients you added. */
    val added: List<RecipeIngredient> = emptyList(),
    val note: String = "",
) {
    val changesIngredients: Boolean get() = lines.isNotEmpty() || added.isNotEmpty()
    val isEmpty: Boolean get() = !changesIngredients && note.isBlank()
}

/** An ingredient as you'll cook it. [index] is its place in the published recipe (null for one you added). */
data class CookLine(
    val index: Int?,
    val published: RecipeIngredient?,
    val amount: Double?,
    val unit: String,
    val item: String,
    val dept: Dept?,
    val removed: Boolean,
) {
    val edited: Boolean
        get() = published == null || removed || amount != published.amount || unit != published.unit || item != published.item
    val isHeading: Boolean get() = published?.isHeading == true
    /** The published line, or your version of it. */
    val text: String
        get() = when {
            published != null && !edited -> published.line
            amount == null -> item
            else -> "${unitAmount(amount, unit)} $item"
        }
}

/** The recipe's ingredients with your edits applied (removed lines are kept, flagged, so they can be restored). */
fun Recipe.cookLines(edit: RecipeEdit?): List<CookLine> =
    ingredients.mapIndexed { i, ing ->
        val e = edit?.lines?.get(i)
        if (e == null) CookLine(i, ing, ing.amount, ing.unit, ing.item, ing.dept, false)
        else CookLine(i, ing, e.amount, e.unit, e.item, ing.dept, e.removed)
    } + edit?.added.orEmpty().map { CookLine(null, null, it.amount, it.unit, it.item, it.dept, false) }

/**
 * More of a recipe's own meat, to bring a meal up to protein: never a different meat. [item] is the recipe's own
 * shopping-list name for it, so the extra adds into that line; [unit] and [unitGrams] say how it's counted (ounces,
 * weighed raw, or cups of cooked chicken), in steps of [step]. Values: USDA FoodData Central ([foodId]).
 */
data class TopUp(val foodId: String, val item: String, val name: String, val unit: String, val unitGrams: Double, val step: Double, val raw: Boolean) {
    fun text(units: Double): String = if (unit == "oz") "${amountText(units)} oz more $name" + if (raw) " (raw weight)" else ""
        else "${unitAmount(units, unit.substringBefore(' '))} more $name"
}

/**
 * One meal of a recipe: [servings] of the label serving, plus (when the recipe says to serve it with rice) a cup of
 * cooked rice, plus [topUpUnits] more of the recipe's own meat ([topUp]) when the recipe alone falls short of the
 * meal's protein.
 */
data class Portion(val recipe: Recipe, val servings: Double, val riceGrams: Int, val topUp: TopUp? = null, val topUpUnits: Double = 0.0) {
    val topUpGrams: Int get() = if (topUp == null) 0 else (topUpUnits * topUp.unitGrams).roundToInt()
    val topUpText: String? get() = if (topUp != null && topUpUnits > 0) topUp.text(topUpUnits) else null
    val extras: List<Ingredient>
        get() = listOfNotNull(
            if (riceGrams > 0) Ingredient("rice", riceGrams, "White rice (cooked)",
                "${amountText(riceGrams / MealPrep.RICE_CUP_G.toDouble())} cup cooked", MealPrep.RICE_CUP_G, "cups cooked") else null,
            if (topUp != null && topUpUnits > 0) Ingredient(topUp.foodId, topUpGrams, topUp.item, topUp.text(topUpUnits)) else null,
        )
    val macros: Macros get() = extras.fold(recipe.perServing * servings) { a, i -> a + i.macros }

    /** "2½ cups (633 g)", "1 burrito (322 g)", "9 meatballs (471 g)": the recipe part of the meal. */
    val amount: String
        get() {
            val size = recipe.servingSize
            // Two-part servings ("1 cup chicken curry, ⅓ cup rice", "½ cup meat and 1 bun") are counted as servings.
            if (Regex(""", | and | with """).containsMatchIn(size)) {
                return "${amountText(servings)} serving${if (servings > 1) "s" else ""} (each $size)"
            }
            val lead = size.substringBefore(' ')
            val per = parseAmount(lead) ?: return "${amountText(servings)} × $size"
            val noun = size.removePrefix(lead).substringBefore('(').trim()
            val grams = Regex("""\((\d+)\s*g\)""").find(size)?.groupValues?.get(1)?.toIntOrNull()
            val total = per * servings
            val first = noun.substringBefore(' ')
            val word = if (total > 1.0 && !first.endsWith("s")) first + "s" else first
            val text = "${amountText(total)} $word${noun.removePrefix(first)}"
            return if (grams != null) "$text (${(grams * servings).roundToInt()} g)" else text
        }

    /** The whole meal in one line: "2½ cups (633 g) + 1 cup cooked rice + 3 oz more chicken (raw weight)". */
    val description: String
        get() = (listOf(amount) + extras.map { if (it.foodId == "rice") "${it.hint} rice" else it.hint }).joinToString(" + ")
}

/** "1½" → 1.5, "½" → 0.5, "3" → 3.0. */
internal fun parseAmount(s: String): Double? {
    val fr = mapOf('½' to .5, '¼' to .25, '¾' to .75, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0, '⅛' to .125)
    if (s.isEmpty()) return null
    val last = s.last()
    return if (last in fr) (if (s.length == 1) 0.0 else s.dropLast(1).toDoubleOrNull() ?: return null) + fr.getValue(last)
    else s.toDoubleOrNull()
}

/** A week's lunches and dinners: the recipes you picked (or the default menu), Monday to Sunday. */
class WeekMenu(val week: Int, picks: List<PrepPick>, val chosen: Boolean) {
    val picks: List<PrepPick> = MealPrep.normalize(picks)
    val recipes: List<Recipe> = this.picks.map { allRecipes.getValue(it.recipeId) }

    /**
     * The 14 meals, lunches Monday–Sunday then dinners. Dealt round-robin for day-to-day variety; if that puts the same
     * recipe at lunch and dinner on a day (uneven splits), each recipe's meals are laid end to end instead, which keeps
     * lunch and dinner different every day as long as no recipe has more than 7 of the 14 meals.
     */
    private val sequence: List<Recipe> = run {
        val left = this.picks.map { it.meals }.toIntArray()
        val out = mutableListOf<Recipe>()
        while (out.size < MealPrep.MEALS_PER_WEEK) {
            for (i in left.indices) if (left[i] > 0 && out.size < MealPrep.MEALS_PER_WEEK) { out += recipes[i]; left[i]-- }
        }
        val clash = (0 until 7).any { out[it] == out[it + 7] }
        if (clash) this.picks.flatMapIndexed { i, pk -> List(pk.meals) { recipes[i] } } else out
    }

    fun recipeFor(slot: MealSlot, day: DayOfWeek): Recipe? = when (slot) {
        MealSlot.BREAKFAST -> Nutrition.breakfast.recipe
        MealSlot.LUNCH -> sequence[day.value - 1]
        MealSlot.DINNER -> sequence[7 + day.value - 1]
    }

    fun meal(slot: MealSlot, day: DayOfWeek): Meal =
        if (slot == MealSlot.BREAKFAST) Nutrition.breakfast else MealPrep.meal(recipeFor(slot, day)!!, slot)

    /** Calories in the day's three meals. */
    fun baseKcal(day: DayOfWeek): Double = MealSlot.entries.sumOf { meal(it, day).macros.kcal }

    /** What to cook on prep day: each picked recipe, plus the breakfast muffins. Rounded up to a half batch. */
    val batches: List<PrepBatch> by lazy {
        this.picks.map { pk ->
            val r = allRecipes.getValue(pk.recipeId)
            val portion = MealPrep.portion(r)
            PrepBatch(r, halfUp(pk.meals * portion.servings / r.servings), pk.meals, portion)
        } + Nutrition.breakfast.let { b ->
            val r = b.recipe!!
            PrepBatch(r, halfUp(7 * b.recipeServings / r.servings), 7, null)
        }
    }

    private fun halfUp(x: Double) = (ceil(x * 2 - 1e-9) / 2).coerceAtLeast(0.5)
}

object MealPrep {
    /** One lunch or dinner: about a third of the day's food once breakfast is counted (see [Nutrition.target]). */
    const val MEAL_KCAL = 650.0
    /** Protein per lunch and dinner so the day reaches about 2 g/kg with the light breakfast (Nutrition.PROTEIN_G_PER_KG). */
    const val MEAL_PROTEIN = 60.0
    /** Don't pile on more than this from the recipe alone (e.g. shredded salsa chicken): the fuel servings fill the rest. */
    const val MEAL_PROTEIN_MAX = 75.0
    const val MEALS_PER_WEEK = 14
    /** More than four recipes in one prep session is a lot of cooking. */
    const val MAX_PICKS = 4
    const val RICE_CUP_G = 158
    const val OZ_G = 28.35
    /** USDA FoodData Central 171077 (raw boneless skinless breast): "1 piece" = 272 g, used for recipes that count breasts. */
    const val BREAST_G = 272.0
    /** USDA FoodData Central 171477 (roasted chicken breast meat): "1 cup, chopped or diced" = 140 g. */
    const val COOKED_CHICKEN_CUP_G = 140.0
    /** New recipes join the deck a few a week (each recipe's [Recipe.deckWeek]); "new" for that week's deck. */
    const val NEW_PER_WEEK_MAX = 3

    /** Every lunch and dinner recipe, including ones that haven't joined the deck yet (no breakfast, snacks or desserts). */
    val deck: List<Recipe> by lazy { allRecipes.values.filter { it.style != "Breakfast" } }
    val styles: List<String> by lazy { deck.map { it.style }.distinct() }

    /** The swipe deck for a plan week: recipes that have joined by then. */
    fun deck(week: Int): List<Recipe> = deck.filter { it.deckWeek <= week }

    /** Recipes joining the deck in [week]. */
    fun newIn(week: Int): List<Recipe> = deck.filter { it.deckWeek == week && it.deckWeek > 0 }

    fun recipe(id: String): Recipe? = allRecipes[id]

    /**
     * More of the recipe's own meat (its first meat ingredient) for the protein top-up, or null when that meat isn't
     * one the app can add (a whole chicken, stew meat, a roast, thighs counted by the piece): those recipes are
     * portioned from the recipe alone. Ground beef is counted at 85% lean, raw (the leanest the recipes ask for).
     */
    fun topUpFor(r: Recipe): TopUp? {
        val item = r.ingredients.firstOrNull { it.dept == Dept.MEAT }?.item ?: return null
        return when (item) {
            ShopMerge.CHICKEN, "Chicken, boneless & skinless (breasts or thighs)" ->
                TopUp("chicken_raw", item, "chicken", "oz", OZ_G, 1.0, raw = true)
            "Lean ground beef (15% fat)", "Lean ground beef", "Ground beef" ->
                TopUp("beef_raw", item, "ground beef", "oz", OZ_G, 1.0, raw = true)
            "Lean ground turkey or beef (15% fat)" -> TopUp("beef_raw", item, "ground turkey or beef", "oz", OZ_G, 1.0, raw = true)
            "Lean ground turkey" -> TopUp("turkey_raw", item, "ground turkey", "oz", OZ_G, 1.0, raw = true)
            "Cooked chicken" -> TopUp("chicken_roasted", item, "cooked chicken (chopped)", "cup chopped", COOKED_CHICKEN_CUP_G, 0.25, raw = false)
            "Cooked turkey" -> TopUp("turkey_roasted", item, "cooked turkey", "oz", OZ_G, 1.0, raw = false)
            else -> null
        }
    }

    private val portions = HashMap<String, Portion>()
    fun portion(r: Recipe): Portion = synchronized(portions) { portions.getOrPut(r.id) { computePortion(r) } }

    /**
     * The meal: label servings in steps of [Recipe.portionStep] closest to [MEAL_KCAL], capped near [MEAL_PROTEIN_MAX];
     * if that's short of [MEAL_PROTEIN], more of the recipe's own meat ([topUpFor]) makes up the gap — it adds
     * straight into that meat's line on the shopping list.
     */
    private fun computePortion(r: Recipe): Portion {
        val rice = if (r.sideNote != null) RICE_CUP_G else 0
        val riceM = Ingredient("rice", rice, "").macros
        val top = topUpFor(r)
        val proteinPerUnit = top?.let { usdaFoods.getValue(it.foodId).protein / 100 * it.unitGrams }
        val step = r.portionStep
        val k = r.perServing.kcal
        val p = r.perServing.protein
        val ideal = minOf((MEAL_KCAL - riceM.kcal) / k, (MEAL_PROTEIN_MAX - riceM.protein) / p)
        val lo = floor(ideal / step) * step
        return listOf(lo - step, lo, lo + step).filter { it >= step }.distinct().map { s ->
            val protein = s * p + riceM.protein
            val units = if (protein >= MEAL_PROTEIN || top == null) 0.0
                else Math.round((MEAL_PROTEIN - protein) / proteinPerUnit!! / top.step) * top.step
            Portion(r, s, rice, top, units)
        }.minBy { po ->
            val m = po.macros
            abs(m.kcal - MEAL_KCAL) + (if (m.protein < MEAL_PROTEIN - 6) 100 else 0) + (if (m.protein > MEAL_PROTEIN_MAX + 2) 100 else 0)
        }
    }

    fun meal(r: Recipe, slot: MealSlot): Meal {
        val p = portion(r)
        return Meal("r_${r.id}", slot, r.title, p.extras, p.description, "", r.id, p.servings)
    }

    /** Before you pick anything: the two menus the app has always used, alternating weekly. */
    fun defaultPicks(week: Int): List<PrepPick> = if (Math.floorMod(week, 2) == 0)
        listOf(PrepPick("chicken-pepper-bake", 7), PrepPick("sweet-and-sour-chicken", 7))
    else listOf(PrepPick("chicken-and-black-bean-salsa-burritos", 7), PrepPick("chicken-cabbage-stir-fry", 7))

    fun menu(week: Int, chosen: List<PrepPick>?): WeekMenu {
        val valid = chosen.orEmpty().filter { it.recipeId in allRecipes && allRecipes.getValue(it.recipeId).style != "Breakfast" }
        return if (valid.isEmpty()) WeekMenu(week, defaultPicks(week), false) else WeekMenu(week, valid, true)
    }

    /** 14 meals shared as evenly as possible, extra ones to the first picks. */
    fun split(n: Int): List<Int> = List(n) { i -> MEALS_PER_WEEK / n + if (i < MEALS_PER_WEEK % n) 1 else 0 }

    /** Picks whose meals don't add up to 14 (or have a zero) are shared out evenly again. */
    fun normalize(picks: List<PrepPick>): List<PrepPick> {
        val distinct = picks.distinctBy { it.recipeId }.take(MAX_PICKS)
        return if (distinct.isNotEmpty() && distinct.all { it.meals >= 1 } && distinct.sumOf { it.meals } == MEALS_PER_WEEK) distinct
        else distinct.zip(split(distinct.size)) { p, m -> p.copy(meals = m) }
    }

    fun add(picks: List<PrepPick>, id: String): List<PrepPick> {
        if (picks.any { it.recipeId == id } || picks.size >= MAX_PICKS) return picks
        return normalize(picks.map { it.copy(meals = 0) } + PrepPick(id, 0))
    }

    fun remove(picks: List<PrepPick>, id: String): List<PrepPick> =
        normalize(picks.filter { it.recipeId != id }.map { it.copy(meals = 0) })

    /** One more (or fewer) meal of [id], taken from (or given to) the other recipe with the most (fewest) meals. */
    fun adjust(picks: List<PrepPick>, id: String, delta: Int): List<PrepPick> {
        val me = picks.firstOrNull { it.recipeId == id } ?: return picks
        val others = picks.filter { it.recipeId != id }
        val other = (if (delta > 0) others.filter { it.meals > 1 }.maxByOrNull { it.meals } else others.minByOrNull { it.meals })
            ?: return picks
        if (me.meals + delta < 1) return picks
        return picks.map {
            when (it.recipeId) {
                id -> it.copy(meals = it.meals + delta)
                other.recipeId -> it.copy(meals = it.meals - delta)
                else -> it
            }
        }
    }

    /**
     * The week's shopping: each recipe's ingredients (with your edits) times the batches cooked, the protein top-ups
     * (more of each recipe's own meat, added into that meat's line) and rice served with the meals, and the breakfast
     * extras. The same thing is added up across recipes even when the recipes name or measure it differently (see
     * [ShopMerge]): 1 lb chicken breast + 3 breasts + the extra ounces become one weight; teaspoons, tablespoons and
     * cups become one volume.
     */
    fun shoppingList(weekDays: List<PlannedDay>, menu: WeekMenu, edits: Map<String, RecipeEdit>): List<ShopItem> {
        if (weekDays.isEmpty()) return emptyList()
        val lines = mutableListOf<ShopMerge.Line>()
        for (b in menu.batches) for (line in b.recipe.cookLines(edits[b.recipe.id])) {
            val dept = line.dept ?: continue
            if (line.removed || line.isHeading || line.item.isBlank()) continue
            val item = line.item.trim()
            if (item == "Salt & black pepper") {          // "½ teaspoon each salt and black pepper"
                val unit = line.unit.removeSuffix(" each")
                lines += ShopMerge.Line("Salt", line.amount?.times(b.batches), unit, dept, b.recipe.title)
                lines += ShopMerge.Line("Black pepper", line.amount?.times(b.batches), unit, dept, b.recipe.title)
            } else lines += ShopMerge.Line(item, line.amount?.times(b.batches), line.unit, dept, b.recipe.title)
        }
        // Protein top-ups (in each recipe's own meat), rice served with the meals, and other plain foods (the
        // breakfast yogurt and protein powder).
        val grams = linkedMapOf<String, Int>()
        val firstOf = mutableMapOf<String, Ingredient>()
        val topUps = linkedMapOf<Recipe, Double>()
        for (d in weekDays) MealSlot.entries.forEach { s ->
            val r = if (s == MealSlot.BREAKFAST) null else menu.recipeFor(s, d.date.dayOfWeek)
            val top = r?.let { portion(it) }?.takeIf { it.topUpUnits > 0 }
            if (r != null && top != null) topUps[r] = (topUps[r] ?: 0.0) + top.topUpUnits
            menu.meal(s, d.date.dayOfWeek).items.forEach { i ->
                if (top != null && i.foodId == top.topUp!!.foodId) return@forEach   // counted in topUps
                grams[i.foodId] = (grams[i.foodId] ?: 0) + i.grams
                firstOf.putIfAbsent(i.foodId, i)
            }
        }
        for ((r, units) in topUps) {
            val top = portion(r).topUp!!
            lines += ShopMerge.Line(top.item, units, top.unit, Dept.MEAT, r.title, extra = true)
        }
        val plain = mutableListOf<ShopItem>()
        for ((id, g) in grams) {
            if (g <= 0) continue
            val i = firstOf.getValue(id)
            when (id) {
                "rice" -> lines += ShopMerge.Line(ShopMerge.RICE, g / RICE_CUP_G.toDouble(), "cup cooked", Dept.PANTRY, ShopMerge.PLAIN_RICE)
                else -> plain += ShopItem("f:$id", i.label,
                    if (i.unitGrams != null) "${amountText(g.toDouble() / i.unitGrams)} ${i.unitName}" else shopAmount(g), i.dept)
            }
        }
        return (ShopMerge.merge(lines) + plain).sortedWith(compareBy({ it.dept.ordinal }, { it.label.lowercase() }))
    }
}

/**
 * Adds up the week's ingredients the way you'd buy them. Only exact conversions are used (16 oz = 1 lb; 3 tsp = 1 Tbsp;
 * 16 Tbsp = 1 cup) plus one sourced weight: a counted chicken breast is [MealPrep.BREAST_G] (USDA FoodData Central).
 */
object ShopMerge {
    const val CHICKEN = "Chicken breast (boneless, skinless)"
    const val RICE = "White rice (cooked)"
    const val PLAIN_RICE = "Rice with your meals"

    /** One recipe line (already multiplied by the batches cooked); [extra]: a protein top-up, not the recipe's own. */
    data class Line(val item: String, val amount: Double?, val unit: String, val dept: Dept, val recipe: String, val extra: Boolean = false)

    /** The same product named differently by different recipes. */
    private val same = mapOf(
        "Chicken, boneless & skinless (breasts or thighs)" to CHICKEN,
        "Chicken broth" to "Low-sodium chicken broth",
        "Ground cumin" to "Cumin",
    )

    /**
     * "X or Y" ingredients, and ones a recipe names less exactly ("ground beef"), join whichever of the options is
     * already on the week's list (the first found).
     */
    private val either = mapOf(
        "Lean ground turkey or beef (15% fat)" to listOf("Lean ground beef (15% fat)", "Lean ground beef", "Ground beef", "Lean ground turkey"),
        "Lean ground beef" to listOf("Lean ground beef (15% fat)"),
        "Ground beef" to listOf("Lean ground beef (15% fat)", "Lean ground beef"),
        "Shredded cheese (cheddar or Mexican blend)" to listOf("Cheddar cheese (shredded)"),
        "Shredded cheese" to listOf("Cheddar cheese (shredded)", "Shredded cheese (cheddar or Mexican blend)"),
        "Cheese (cubed or shredded)" to listOf("Cheddar cheese (shredded)", "Shredded cheese (cheddar or Mexican blend)", "Shredded cheese"),
        "Mozzarella or Parmesan cheese (optional)" to listOf("Mozzarella cheese (shredded)", "Parmesan cheese (grated)"),
        "Green beans (canned)" to listOf("Cut green beans"),
        "Red bell pepper" to listOf("Bell peppers"),
        "Diced or crushed tomatoes" to listOf("Diced tomatoes", "Crushed tomatoes"),
        "Condensed soup (tomato or cream of mushroom)" to listOf("Cream of mushroom soup"),
        "Bell pepper (small) or jalapeño" to listOf("Bell peppers", "Green bell peppers"),
        "Tomatoes (fresh or canned)" to listOf("Tomatoes (fresh)"),
        "Low-sodium broth (any type)" to listOf("Low-sodium chicken broth", "Low-sodium beef broth"),
        "White or brown rice" to listOf(RICE, "Brown rice"),
        "Mixed vegetables (fresh or frozen)" to listOf("Frozen mixed vegetables"),
    )

    private val tspIn = mapOf("cup" to 48.0, "cups" to 48.0, "Tbsp" to 3.0, "tsp" to 1.0)

    private sealed interface Qty
    private data class Volume(val descriptor: String) : Qty
    private object Weight : Qty
    private data class Can(val sizeOz: Double, val unit: String) : Qty
    private data class Other(val unit: String) : Qty

    /** What [unit] measures, and how many base units (tsp, oz, cans, or the unit itself) one of it is. */
    private fun measure(item: String, unit: String): Pair<Qty, Double> {
        val first = unit.substringBefore(' ')
        val rest = unit.substringAfter(' ', "")
        tspIn[first]?.let { return Volume(rest) to it }
        if (unit == "lb") return Weight to 16.0
        if (unit == "oz") return Weight to 1.0
        if (unit == "breast" && item == CHICKEN) return Weight to MealPrep.BREAST_G / MealPrep.OZ_G
        Regex("""^can \((\d+(?:\.\d+)?) oz\)$""").find(unit)?.let { return Can(it.groupValues[1].toDouble(), unit) to 1.0 }
        return Other(unit) to 1.0
    }

    fun merge(lines: List<Line>): List<ShopItem> {
        val names = lines.map { same[it.item] ?: it.item }.toSet()
        fun canonical(item: String): String {
            val s = same[item] ?: item
            return either[s]?.firstOrNull { it in names } ?: s
        }
        val byItem = linkedMapOf<String, MutableList<Line>>()
        for (l in lines) byItem.getOrPut(canonical(l.item)) { mutableListOf() } += l
        return byItem.map { (item, ls) ->
            val dept = ls.firstOrNull { it.item == item }?.dept ?: ls.first().dept
            val recipes = ls.map { it.recipe }.distinct()
            val notes = buildList {
                // Say when an "X or Y" ingredient was counted in with this one.
                ls.filter { it.item in either && it.item != item }.map { it.item }.distinct().forEach { add("Includes \u201c$it\u201d") }
                if (item == CHICKEN && ls.any { it.unit == "breast" }) add("Breasts counted at about ${amountText(MealPrep.BREAST_G / 453.59)} lb each (USDA)")
                val extra = ls.filter { it.extra }
                if (extra.isNotEmpty()) add("Includes ${amountOf(item, extra)} more to bring meals up to protein")
            }
            ShopItem("r:$item", item, amountOf(item, ls), dept, recipes, notes.joinToString(" · "))
        }
    }

    private fun amountOf(item: String, ls: List<Line>): String {
        if (ls.any { it.amount == null }) {
            val known = ls.filter { it.amount != null }
            return if (known.isEmpty()) "as needed" else amountOf(item, known) + " + some"
        }
        val totals = linkedMapOf<Qty, Double>()
        for (l in ls) {
            val (q, k) = measure(item, l.unit)
            // Cans of nearly the same size (14.5, 15, 15.5 oz) are the same can on the shelf.
            val key = if (q is Can) totals.keys.filterIsInstance<Can>().firstOrNull { abs(it.sizeOz - q.sizeOz) / q.sizeOz <= 0.07 } ?: q else q
            totals[key] = (totals[key] ?: 0.0) + l.amount!! * k
        }
        val sizes = ls.mapNotNull { (measure(item, it.unit).first as? Can)?.sizeOz }.distinct()
        return totals.map { (q, v) ->
            when (q) {
                is Volume -> volumeText(v, q.descriptor)
                Weight -> if (v >= 16 || ls.any { it.unit != "oz" }) unitAmount(roundUp(v / 16, 8), "lb") else "${amountText(roundUp(v, 1))} oz"
                is Can -> {
                    val same = sizes.filter { abs(it - q.sizeOz) / q.sizeOz <= 0.07 }.sorted()
                    val unit = if (same.size > 1) "can (${fmtOz(same.first())}–${fmtOz(same.last())} oz)" else q.unit
                    unitAmount(ceil(v - 1e-9), unit)
                }
                is Other -> unitAmount(if (whole(q.unit)) ceil(v - 1e-9) else v, q.unit)
            }
        }.joinToString(" + ")
    }

    private fun fmtOz(x: Double) = if (x == Math.floor(x)) x.toInt().toString() else x.toString()

    /** Rounded up to the nearest 1/[per] (so the list never says less than the recipes need). */
    private fun roundUp(x: Double, per: Int) = ceil(x * per - 1e-6) / per

    /** In cups, tablespoons or teaspoons, whichever says it exactly (to within 1%) in the biggest unit. */
    private fun volumeText(tsp: Double, descriptor: String): String {
        for ((unit, k, min) in listOf(Triple("cup", 48.0, 0.25), Triple("Tbsp", 3.0, 1.0))) {
            val v = tsp / k
            val r = Math.round(v * 8) / 8.0
            if (v >= min && abs(r - v) <= 0.01 * v) return unitAmount(r, listOf(unit, descriptor).filter { it.isNotEmpty() }.joinToString(" "))
        }
        if (tsp >= 12) return unitAmount(roundUp(tsp / 48, 8), listOf("cup", descriptor).filter { it.isNotEmpty() }.joinToString(" "))
        return unitAmount(roundUp(tsp, 8), listOf("tsp", descriptor).filter { it.isNotEmpty() }.joinToString(" "))
    }

    /** Things bought whole (a count, cloves, heads, packages) round up: you can't buy half an onion. */
    private fun whole(unit: String) = unit.isEmpty() || unit.substringBefore(' ') in
        setOf("clove", "head", "stalk", "breast", "thigh", "leaf", "slice", "package", "jar", "small", "large")
}

