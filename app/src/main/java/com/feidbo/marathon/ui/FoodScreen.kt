package com.feidbo.marathon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.core.Nutrition
import com.feidbo.marathon.core.Plan
import com.feidbo.marathon.core.RecipeEdit
import com.feidbo.marathon.core.WeekMenu
import com.feidbo.marathon.core.shortDate
import com.feidbo.marathon.ui.theme.StatusColors
import kotlin.math.roundToInt

/** What the Food tab can change. */
class FoodActions(
    val onToggleShop: (Int, String) -> Unit = { _, _ -> },
    /** Adds a recipe to a week's prep; false if it was already in or the week is full. */
    val onAddPick: (Int, String) -> Boolean = { _, _ -> false },
    val onRemovePick: (Int, String) -> Unit = { _, _ -> },
    val onAdjustPick: (Int, String, Int) -> Unit = { _, _, _ -> },
    val onSaveEdit: (String, RecipeEdit) -> Unit = { _, _ -> },
    val onToggleCooked: (Int, String) -> Unit = { _, _ -> },
)

/** The Food tab: pick recipes, shop for them, cook them. */
enum class FoodTab(val title: String) { RECIPES("🍽️ Recipes"), SHOP("🛒 Shop"), COOK("👩‍🍳 Cook") }

/** The plan week being planned: next week's prep unless you switch. */
class PrepWeek(val thisWeek: Int, val hasNext: Boolean, val week: Int) {
    val isNext: Boolean get() = week != thisWeek
}

/** The week's menu as you'll eat it: your picks for that week, or the default menu. */
fun menuFor(state: UiState, week: Int): WeekMenu = MealPrep.menu(week, state.data.prepPicks[week])

/** "Dec 14 – Dec 20" for a plan week. */
fun weekRange(state: UiState, week: Int): String {
    val days = state.schedule.days.filter { it.original.week == week }
    return if (days.isEmpty()) "" else "${shortDate(days.first().date)} – ${shortDate(days.last().date)}"
}

@Composable
fun FoodScreen(state: UiState, actions: FoodActions, initialTab: FoodTab = FoodTab.RECIPES) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    // Before the plan starts, plan its first week; after race day there's nothing left to prep.
    val sd = state.schedule.on(state.today)
    val thisWeek = sd?.original?.week ?: if (state.today < Plan.start) 0 else null
    val hasNext = thisWeek != null && state.schedule.days.any { it.original.week == thisWeek + 1 }
    // Prep is on Sunday for the Monday–Sunday week after it, so everything plans next week by default.
    var pickNext by rememberSaveable(thisWeek) { mutableStateOf(sd != null) }
    val prepWeek = thisWeek?.let { PrepWeek(it, hasNext, if (pickNext && hasNext) it + 1 else it) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Food", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
        if (prepWeek != null) {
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
            if (prepWeek == null) {
                SectionCard { Text("Meal prep follows your training plan (${shortDate(Plan.start)} – ${shortDate(Plan.raceDay)}).") }
                return@Column
            }
            val weekChips: @Composable () -> Unit = {
                if (prepWeek.hasNext && sd != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !prepWeek.isNext, onClick = { pickNext = false },
                            label = { Text("This week", maxLines = 1) })
                        FilterChip(selected = prepWeek.isNext, onClick = { pickNext = true },
                            label = { Text("Next week · ${weekRange(state, prepWeek.thisWeek + 1)}", maxLines = 1) })
                    }
                } else {
                    Text(weekRange(state, prepWeek.week), style = MaterialTheme.typography.labelLarge)
                }
            }
            when (tab) {
                FoodTab.RECIPES -> RecipesPage(state, prepWeek, actions, weekChips) { tab = FoodTab.SHOP }
                FoodTab.SHOP -> ShopPage(state, prepWeek, actions, weekChips) { tab = FoodTab.RECIPES }
                FoodTab.COOK -> CookPage(state, prepWeek, actions, weekChips) { tab = FoodTab.RECIPES }
            }
            Text(footerText(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** The meals' range, worked out from the recipes themselves so it stays true as recipes are added. */
internal fun footerText(): String {
    val meals = MealPrep.deck.map { MealPrep.portion(it).macros.kcal }
    val lo = meals.min()
    val hi = meals.max()
    val breakfast = Nutrition.breakfast.macros.kcal
    fun r50(x: Double) = "%,d".format((Math.round(x / 50) * 50).toInt())
    return "Each lunch and dinner has about ${MealPrep.MEAL_PROTEIN.toInt()} g protein and about ${MealPrep.MEAL_KCAL.toInt()} kcal " +
        "(${r50(lo)}–${r50(hi)}; the ground-beef dishes run highest, since the extra beef that tops up their protein also adds fat). " +
        "With breakfast that's about ${r50(breakfast + 2 * lo)}–${r50(breakfast + 2 * hi)} kcal a day, usually below what you burn, " +
        "especially on running days — eat more around big runs, and more overall if you feel run down. Recipes and nutrition " +
        "labels: Food Hero (Oregon State University Extension Service) and Spend Smart. Eat Smart. (Iowa State University " +
        "Extension and Outreach). Plain foods and protein top-ups: USDA FoodData Central."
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
