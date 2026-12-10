package com.feidbo.marathon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.feidbo.marathon.core.Game
import com.feidbo.marathon.core.Meal
import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.core.MealSlot
import com.feidbo.marathon.core.Nutrition
import com.feidbo.marathon.core.NutritionProfile
import com.feidbo.marathon.core.Plan
import com.feidbo.marathon.core.Recipe
import com.feidbo.marathon.core.RecipeEdit
import com.feidbo.marathon.core.ScheduledDay
import com.feidbo.marathon.core.WeekMenu
import com.feidbo.marathon.core.cookLines
import com.feidbo.marathon.core.fmt
import com.feidbo.marathon.core.formatMiles
import com.feidbo.marathon.core.shortDate
import com.feidbo.marathon.ui.theme.StatusColors
import kotlin.math.roundToInt

/** What the Food tab can change. */
class FoodActions(
    val onProfile: (NutritionProfile) -> Unit,
    val onToggleMeal: (Int, String) -> Unit,
    val onToggleShop: (Int, String) -> Unit,
    val onWeighIn: (Int, Double) -> Unit,
    /** Adds a recipe to a week's prep; false if it was already in or the week is full. */
    val onAddPick: (Int, String) -> Boolean = { _, _ -> false },
    val onRemovePick: (Int, String) -> Unit = { _, _ -> },
    val onAdjustPick: (Int, String, Int) -> Unit = { _, _, _ -> },
    val onSaveEdit: (String, RecipeEdit) -> Unit = { _, _ -> },
    val onToggleCooked: (Int, String) -> Unit = { _, _ -> },
)

/** The Food tab's three pages. */
enum class FoodTab(val title: String) { TODAY("Today"), RECIPES("Recipes"), PREP("Shop & cook") }

/** The plan week the Recipes and Shop & cook pages are planning: next week's prep unless you switch. */
class PrepWeek(val thisWeek: Int, val hasNext: Boolean, val week: Int) {
    val isNext: Boolean get() = week != thisWeek
}

private const val DISCLAIMER = "An estimate, not a dietitian's plan. Calories come from an equation and an assumed activity " +
    "level, and are corrected from your weekly weigh-in. If your running suffers or you feel run down, eat more."

/** The week's menu as you'll eat it: your picks for that week, or the default menu. */
fun menuFor(state: UiState, week: Int): WeekMenu = MealPrep.menu(week, state.data.prepPicks[week])

/** "Dec 14 – Dec 20" for a plan week. */
fun weekRange(state: UiState, week: Int): String {
    val days = state.schedule.days.filter { it.original.week == week }
    return if (days.isEmpty()) "" else "${shortDate(days.first().date)} – ${shortDate(days.last().date)}"
}

@Composable
fun FoodScreen(state: UiState, actions: FoodActions, initialTab: FoodTab = FoodTab.TODAY) {
    val profile = state.data.nutrition
    val sd = state.schedule.on(state.today)
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    // Prep is on Sunday for the Monday–Sunday week after it, so Recipes and Shop & cook plan next week by default.
    val thisWeek = sd?.original?.week
    val hasNext = thisWeek != null && state.schedule.days.any { it.original.week == thisWeek + 1 }
    var pickNext by rememberSaveable(thisWeek) { mutableStateOf(true) }
    val prepWeek = thisWeek?.let { PrepWeek(it, hasNext, if (pickNext && hasNext) it + 1 else it) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Food", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
        val tabs = profile.enabled && sd != null && prepWeek != null
        if (tabs) {
            TabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
                FoodTab.entries.forEach { t ->
                    Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.title, maxLines = 1) })
                }
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!profile.enabled) {
                SectionCard {
                    Text("🥗 Meal plan for getting leaner", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Swipe through tested lunch and dinner recipes, prep them once a week and shop from one list. About " +
                            "${profile.deficitPct}% under maintenance on training-block days (roughly 1 lb a week), none in the " +
                            "taper or on race days, and about ${Nutrition.proteinTarget(profile)} g of protein a day to keep muscle.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { actions.onProfile(profile.copy(enabled = true)) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Turn on the meal plan")
                    }
                }
                ProfileCard(profile, actions)
                return@Column
            }
            if (sd == null || prepWeek == null) {
                SectionCard { Text("The meal plan follows your training plan (${shortDate(Plan.start)} – ${shortDate(Plan.raceDay)}).") }
                ProfileCard(profile, actions)
                return@Column
            }
            val weekChips: @Composable () -> Unit = {
                if (prepWeek.hasNext) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !prepWeek.isNext, onClick = { pickNext = false },
                            label = { Text("This week", maxLines = 1) })
                        FilterChip(selected = prepWeek.isNext, onClick = { pickNext = true },
                            label = { Text("Next week · ${weekRange(state, prepWeek.thisWeek + 1)}", maxLines = 1) })
                    }
                }
            }
            when (tab) {
                FoodTab.TODAY -> TodayFood(state, sd, actions) { pickNext = true; tab = FoodTab.RECIPES }
                FoodTab.RECIPES -> RecipesPage(state, prepWeek, actions, weekChips) { tab = FoodTab.PREP }
                FoodTab.PREP -> PrepPage(state, prepWeek, actions, weekChips) { tab = FoodTab.RECIPES }
            }
            Text(DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TodayFood(state: UiState, sd: ScheduledDay, actions: FoodActions, onPickRecipes: () -> Unit) {
    val profile = state.data.nutrition
    val day = sd.day
    val menu = menuFor(state, sd.original.week)
    val target = Nutrition.target(profile, day, menu)
    val checks = state.data.mealChecks[day.index].orEmpty()

    SectionCard {
        Text("Today's target", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("${target.kcal}", "kcal", Modifier.weight(1f))
            Stat("${target.proteinG} g", "protein", Modifier.weight(1f))
            Stat("${target.fuelServings}", "fuel servings", Modifier.weight(1f))
        }
        Text(
            "Maintenance today is about ${target.maintenanceKcal} kcal" +
                (if (day.run.isRun) " (including ${formatMiles(day.miles)} mi of running)" else "") + ". ${target.note}",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
        )
        val low = target.energyAvailability < Nutrition.LOW_ENERGY_AVAILABILITY
        Text(
            "Energy availability: ${fmt("%.0f", target.energyAvailability)} kcal per kg of lean mass " +
                "(warning line ${Nutrition.LOW_ENERGY_AVAILABILITY.roundToInt()}).",
            style = MaterialTheme.typography.labelMedium,
            color = if (low) StatusColors.warn else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Today's meals", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("all three: +${Game.MEALS_XP} XP", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MealSlot.entries.forEach { slot ->
            MealRow(slot, menu.meal(slot, sd.date.dayOfWeek), state.data.recipeEdits, slot.name in checks) {
                actions.onToggleMeal(day.index, slot.name)
            }
        }
        if (!menu.chosen) {
            OutlinedButton(onClick = onPickRecipes, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("🍽️  Swipe to pick next week's lunches & dinners")
            }
        }
        if (target.fuelServings > 0) {
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
            Text("Fuel servings · ${target.fuelServings} today", style = MaterialTheme.typography.titleSmall)
            Text(
                "Extra carbohydrate for your run, about ${Nutrition.FUEL_KCAL} kcal each — best before or after it. " +
                    "Any of: " + Nutrition.fuelOptions.joinToString("; ") { it.name } + ".",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                (1..target.fuelServings.coerceAtMost(8)).forEach { n ->
                    val key = "fuel$n"
                    CheckIcon(key in checks, "Fuel serving $n") { actions.onToggleMeal(day.index, key) }
                }
            }
        }
        Text("Recipes: Food Hero (Oregon State University Extension), nutrition from each recipe's label. Plain foods: USDA FoodData Central.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp))
    }

    TimingCard()
    WeighInCard(state, sd.index, actions)
    ProfileCard(profile, actions)
}

@Composable
internal fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
internal fun CheckIcon(done: Boolean, description: String, onClick: () -> Unit) {
    Icon(
        if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = description,
        tint = if (done) StatusColors.done else MaterialTheme.colorScheme.outline,
        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick),
    )
}

internal fun macroLine(m: com.feidbo.marathon.core.Macros): String =
    "${m.kcal.roundToInt()} kcal · ${m.protein.roundToInt()} g protein · ${m.carbs.roundToInt()} g carbs · ${m.fat.roundToInt()} g fat"

@Composable
private fun MealRow(slot: MealSlot, meal: Meal, edits: Map<String, RecipeEdit>, done: Boolean, onToggle: () -> Unit) {
    var open by rememberSaveable(meal.id, slot) { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { open = !open }) {
                Text("${slot.emoji}  ${slot.title}: ${meal.name}", style = MaterialTheme.typography.titleSmall)
                Text(meal.prep, style = MaterialTheme.typography.bodySmall)
                Text(macroLine(meal.macros), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (open) "Hide recipe" else "Recipe", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            CheckIcon(done, if (done) "${slot.title} eaten" else "Mark ${slot.title} eaten", onToggle)
        }
        if (open) {
            meal.recipe?.let { r -> RecipeDetails(r, edits[r.id]) }
            if (meal.away.isNotEmpty()) {
                Text("Travelling: ${meal.away}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** The recipe as Food Hero publishes it (with your changes and notes, if any), and its source. */
@Composable
internal fun RecipeDetails(r: Recipe, edit: RecipeEdit?) {
    Column(Modifier.padding(top = 6.dp)) {
        Text("${r.title} — Food Hero, Oregon State University Extension", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary)
        Text("Makes ${r.makes} · prep ${r.prep} · cook ${r.cook} · label serving ${r.servingSize}: " +
            "${r.perServing.kcal.roundToInt()} kcal, ${fmt("%.0f", r.perServing.protein)} g protein",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        edit?.note?.takeIf { it.isNotBlank() }?.let {
            Text("📝 Your note: $it", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp))
        }
        Text("Ingredients" + if (edit?.changesIngredients == true) " (with your changes ✎)" else "",
            style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        r.cookLines(edit).filter { !it.removed }.forEach {
            if (it.isHeading) Text(it.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 2.dp))
            else Text("•  ${it.text}" + if (it.edited) "  ✎" else "", style = MaterialTheme.typography.bodySmall)
        }
        Text("Directions", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        r.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodySmall) }
        if (r.notes.isNotEmpty()) {
            Text("Notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
            r.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall) }
        }
        Text(r.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TimingCard() {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text("⏰  When to eat", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text("Protein in each of your three meals; fuel servings around your run.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (open) {
            Nutrition.timing.forEach { (title, text) ->
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text(text, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun WeighInCard(state: UiState, dayIndex: Int, actions: FoodActions) {
    var lb by rememberSaveable { mutableStateOf("") }
    val weighIns = state.data.weighIns.sortedBy { it.dayIndex }
    SectionCard {
        Text("⚖️  Weekly weigh-in", style = MaterialTheme.typography.titleMedium)
        Text("Same day each week, first thing in the morning. It corrects the calorie estimate and updates your targets.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            NumberField(lb, { lb = it }, "Weight", Modifier.weight(1f), suffix = "lb")
            Spacer(Modifier.width(8.dp))
            val value = lb.toDoubleOrNull()?.takeIf { it in 90.0..400.0 }
            OutlinedButton(onClick = { value?.let { actions.onWeighIn(dayIndex, it); lb = "" } }, enabled = value != null) { Text("Save") }
        }
        Nutrition.weighInAdvice(weighIns)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        }
        weighIns.takeLast(5).reversed().forEach { w ->
            Text("${shortDate(Plan.days[w.dayIndex].date)}: ${formatMiles(w.lb)} lb", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProfileCard(profile: NutritionProfile, actions: FoodActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    var weight by rememberSaveable(profile.weightLb) { mutableStateOf(formatMiles(profile.weightLb)) }
    var age by rememberSaveable(profile.age) { mutableStateOf(profile.age.toString()) }
    var fat by rememberSaveable(profile.bodyFatPct) { mutableStateOf(formatMiles(profile.bodyFatPct)) }
    var activity by rememberSaveable(profile.activityFactor) { mutableStateOf(profile.activityFactor.toString()) }
    var deficit by rememberSaveable(profile.deficitPct) { mutableStateOf(profile.deficitPct.toString()) }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text("Food settings", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(if (open) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text("${formatMiles(profile.weightLb)} lb · age ${profile.age} · ${formatMiles(profile.bodyFatPct)}% body fat · " +
            "resting ${Nutrition.restingKcal(profile).roundToInt()} kcal",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (open) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                NumberField(weight, { weight = it }, "Weight", Modifier.fillMaxWidth(), suffix = "lb")
                NumberField(age, { if (it.length <= 2) age = it }, "Age", Modifier.fillMaxWidth(), decimal = false)
                NumberField(fat, { fat = it }, "Body fat (rough is fine)", Modifier.fillMaxWidth(), suffix = "%")
                NumberField(activity, { activity = it }, "Daily activity outside training (× resting)", Modifier.fillMaxWidth())
                Text("1.4 is an assumption for a mostly seated job. Lower it if your weight isn't moving after two weeks; raise " +
                    "it if you're losing too fast.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                NumberField(deficit, { if (it.length <= 2) deficit = it }, "Deficit on cutting days", Modifier.fillMaxWidth(),
                    decimal = false, suffix = "%")
                Text("Slow loss (a 19% deficit, 0.7% of body weight a week) kept muscle better than fast loss in athletes " +
                    "(Garthe 2011). 0 turns the cut off and keeps the meals.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        actions.onProfile(profile.copy(
                            weightLb = weight.toDoubleOrNull()?.takeIf { it in 90.0..400.0 } ?: profile.weightLb,
                            age = age.toIntOrNull()?.takeIf { it in 16..90 } ?: profile.age,
                            bodyFatPct = fat.toDoubleOrNull()?.takeIf { it in 4.0..50.0 } ?: profile.bodyFatPct,
                            activityFactor = activity.toDoubleOrNull()?.takeIf { it in 1.1..2.0 } ?: profile.activityFactor,
                            deficitPct = deficit.toIntOrNull()?.takeIf { it in 0..25 } ?: profile.deficitPct,
                        ))
                        open = false
                    }) { Text("Save") }
                    if (profile.enabled) {
                        TextButton(onClick = { actions.onProfile(profile.copy(enabled = false)) }) { Text("Turn the meal plan off") }
                    }
                }
            }
        }
    }
}
