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
 * One meal of a recipe: [servings] of the label serving, plus (when the recipe says to serve it with rice) a cup of
 * cooked rice, plus plain grilled chicken breast when the recipe alone falls short of the meal's protein.
 */
data class Portion(val recipe: Recipe, val servings: Double, val riceGrams: Int, val chickenGrams: Int) {
    val extras: List<Ingredient>
        get() = listOfNotNull(
            if (riceGrams > 0) Ingredient("rice", riceGrams, "White rice (cooked)",
                "${amountText(riceGrams / MealPrep.RICE_CUP_G.toDouble())} cup cooked", MealPrep.RICE_CUP_G, "cups cooked") else null,
            if (chickenGrams > 0) Ingredient("chicken", chickenGrams, MealPrep.TOP_UP_LABEL,
                "${(chickenGrams / MealPrep.OZ_G).roundToInt()} oz cooked") else null,
        )
    val macros: Macros get() = extras.fold(recipe.perServing * servings) { a, i -> a + i.macros }

    /** "2½ cups (633 g)", "1 burrito (322 g)", "9 meatballs (471 g)": the recipe part of the meal. */
    val amount: String
        get() {
            val size = recipe.servingSize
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

    /** The whole meal in one line: "2½ cups (633 g) + 1 cup cooked rice + 2 oz grilled chicken breast". */
    val description: String
        get() = (listOf(amount) + extras.map { if (it.foodId == "rice") "${it.hint} rice" else "${it.hint.removeSuffix(" cooked")} grilled chicken breast" })
            .joinToString(" + ")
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
    val recipes: List<Recipe> = this.picks.map { foodHeroRecipes.getValue(it.recipeId) }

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
            val r = foodHeroRecipes.getValue(pk.recipeId)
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
    const val TOP_UP_LABEL = "Grilled chicken breast (plain)"

    /** Lunch and dinner recipes for the swipe deck (no breakfast, snacks or desserts). */
    val deck: List<Recipe> by lazy { foodHeroRecipes.values.filter { it.style != "Breakfast" } }
    val styles: List<String> by lazy { deck.map { it.style }.distinct() }

    fun recipe(id: String): Recipe? = foodHeroRecipes[id]

    private val portions = HashMap<String, Portion>()
    fun portion(r: Recipe): Portion = synchronized(portions) { portions.getOrPut(r.id) { computePortion(r) } }

    /**
     * The meal: label servings in steps of ½ (whole ones for burritos, meatballs and the like) closest to
     * [MEAL_KCAL], capped near [MEAL_PROTEIN_MAX]; if that's short of [MEAL_PROTEIN], whole ounces of plain grilled
     * chicken breast make up the gap.
     */
    private fun computePortion(r: Recipe): Portion {
        val rice = if (r.sideNote != null) RICE_CUP_G else 0
        val riceM = Ingredient("rice", rice, "").macros
        val chicken = usdaFoods.getValue("chicken")
        val proteinPerOz = chicken.protein / 100 * OZ_G
        val step = if (r.servingSize.contains("cup")) 0.5 else 1.0
        val k = r.perServing.kcal
        val p = r.perServing.protein
        val ideal = minOf((MEAL_KCAL - riceM.kcal) / k, (MEAL_PROTEIN_MAX - riceM.protein) / p)
        val lo = floor(ideal / step) * step
        return listOf(lo - step, lo, lo + step).filter { it >= step }.distinct().map { s ->
            val protein = s * p + riceM.protein
            val oz = if (protein >= MEAL_PROTEIN) 0 else ((MEAL_PROTEIN - protein) / proteinPerOz).roundToInt()
            Portion(r, s, rice, (oz * OZ_G).roundToInt())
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
        val valid = chosen.orEmpty().filter { it.recipeId in foodHeroRecipes && foodHeroRecipes.getValue(it.recipeId).style != "Breakfast" }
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
     * The week's shopping: each recipe's ingredients (with your edits) times the batches cooked, the plain foods eaten
     * with the meals, the breakfast extras and that week's fuel servings. The same item in the same unit is added up;
     * the same item in different units is listed once ("3 + 1½ cups chopped").
     */
    fun shoppingList(p: NutritionProfile, weekDays: List<PlannedDay>, menu: WeekMenu, edits: Map<String, RecipeEdit>): List<ShopItem> {
        if (weekDays.isEmpty()) return emptyList()
        data class Key(val item: String, val unit: String, val dept: Dept)
        val amounts = linkedMapOf<Key, Double?>()
        val usedBy = mutableMapOf<String, LinkedHashSet<String>>()
        for (b in menu.batches) for (line in b.recipe.cookLines(edits[b.recipe.id])) {
            val dept = line.dept ?: continue
            if (line.removed || line.isHeading || line.item.isBlank()) continue
            val k = Key(line.item.trim(), if (line.unit == "cups") "cup" else line.unit, dept)
            amounts[k] = if (line.amount == null || (k in amounts && amounts[k] == null)) null
            else (amounts[k] ?: 0.0) + line.amount * b.batches
            usedBy.getOrPut(k.item) { linkedSetOf() } += b.recipe.title
        }
        // Teaspoons fold into tablespoons when the same item is also measured in tablespoons (3 tsp = 1 Tbsp).
        for (k in amounts.keys.filter { it.unit == "tsp" }.toList()) {
            val tbsp = Key(k.item, "Tbsp", k.dept)
            val tsp = amounts[k]
            if (tbsp in amounts && tsp != null && amounts[tbsp] != null) {
                amounts[tbsp] = amounts.getValue(tbsp)!! + tsp / 3
                amounts.remove(k)
            }
        }
        // Things bought whole (a count, cloves, cans, packages) round up: you can't buy half an onion.
        fun whole(unit: String) = unit.isEmpty() || unit.substringBefore(' ') in
            setOf("clove", "head", "stalk", "breast", "leaf", "slice", "can", "package", "jar", "small", "large")
        val fromRecipes = amounts.entries.groupBy { it.key.item to it.key.dept }.map { (id, entries) ->
            val parts = entries.map { (k, amt) ->
                val a = amt?.let { if (whole(k.unit)) ceil(it - 1e-9) else it }
                if (a == null) "as needed" else unitAmount(a, k.unit)
            }.distinct()
            ShopItem("r:${id.first}", id.first, parts.joinToString(" + "), id.second, usedBy[id.first].orEmpty().toList())
        }
        val grams = linkedMapOf<String, Int>()
        val firstOf = mutableMapOf<String, Ingredient>()
        fun add(i: Ingredient, times: Int = 1) {
            grams[i.foodId] = (grams[i.foodId] ?: 0) + i.grams * times
            firstOf.putIfAbsent(i.foodId, i)
        }
        var fuel = 0
        for (d in weekDays) {
            MealSlot.entries.forEach { s -> menu.meal(s, d.date.dayOfWeek).items.forEach { add(it) } }
            fuel += Nutrition.target(p, d, menu).fuelServings
        }
        // Spread the fuel servings evenly over the four options.
        Nutrition.fuelOptions.forEachIndexed { i, m ->
            m.items.forEach { add(it, (fuel + Nutrition.fuelOptions.size - 1 - i) / Nutrition.fuelOptions.size) }
        }
        val plain = grams.filterValues { it > 0 }.map { (id, g) ->
            val i = firstOf.getValue(id)
            val amount = when {
                id == "chicken" -> shopAmount(g) + " cooked"
                i.unitGrams != null && i.unitName == "tsp" && g.toDouble() / i.unitGrams >= 12 ->
                    // 48 tsp = 1 cup
                    "${amountText(g.toDouble() / i.unitGrams)} tsp (about ${amountText(Math.round(g.toDouble() / i.unitGrams / 48 * 4) / 4.0)} cup)"
                i.unitGrams != null -> "${amountText(g.toDouble() / i.unitGrams)} ${i.unitName}"
                else -> shopAmount(g)
            }
            val note = if (id == "chicken") "Buy more raw: chicken loses weight as it cooks" else ""
            ShopItem("f:$id", i.label, amount, i.dept, note = note)
        }
        return (fromRecipes + plain).sortedWith(compareBy({ it.dept.ordinal }, { it.label.lowercase() }))
    }
}
