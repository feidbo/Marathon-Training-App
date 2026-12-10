package com.feidbo.marathon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.feidbo.marathon.core.Dept
import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.core.Nutrition
import com.feidbo.marathon.core.PrepBatch
import com.feidbo.marathon.core.amountText
import com.feidbo.marathon.core.cookLines
import com.feidbo.marathon.core.unitAmount
import com.feidbo.marathon.ui.theme.StatusColors
import kotlin.math.roundToInt

/**
 * Shop & cook: the week's picks (and how the 14 meals are shared), the shopping list by aisle, and a cook view for
 * each batch with the amounts already multiplied.
 */
@Composable
internal fun PrepPage(state: UiState, prep: PrepWeek, actions: FoodActions, weekChips: @Composable () -> Unit, onPickRecipes: () -> Unit) {
    val week = prep.week
    val menu = menuFor(state, week)
    val edits = state.data.recipeEdits
    val weekDays = state.schedule.days.filter { it.original.week == week }.map { it.day }
    var cooking by rememberSaveable { mutableStateOf<String?>(null) }

    // 1 — the plan.
    SectionCard {
        Text(if (prep.isNext) "Next week's prep" else "This week's prep", style = MaterialTheme.typography.titleMedium)
        Text("${weekRange(state, week)} · ${MealPrep.MEALS_PER_WEEK} lunches & dinners, plus 7 breakfasts. Shop, then cook once.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        weekChips()
        if (!menu.chosen) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("You haven't picked recipes for this week, so it uses the default menu below.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onPickRecipes, modifier = Modifier.padding(top = 6.dp)) { Text("🍽️  Swipe recipes") }
                }
            }
        }
        menu.picks.forEach { pk ->
            val r = MealPrep.recipe(pk.recipeId) ?: return@forEach
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(lookOf(r.style).emoji, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 8.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    Text(MealPrep.portion(r).description, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
                if (menu.chosen && menu.picks.size > 1) {
                    IconButton(onClick = { actions.onAdjustPick(week, r.id, -1) }, enabled = pk.meals > 1) {
                        Icon(Icons.Filled.Remove, contentDescription = "One meal fewer of ${r.title}")
                    }
                }
                Text("${pk.meals}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (menu.chosen && menu.picks.size > 1) {
                    IconButton(onClick = { actions.onAdjustPick(week, r.id, +1) }) {
                        Icon(Icons.Filled.Add, contentDescription = "One meal more of ${r.title}")
                    }
                } else Text(" meals", style = MaterialTheme.typography.labelMedium)
                if (menu.chosen) {
                    IconButton(onClick = { actions.onRemovePick(week, r.id) }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove ${r.title}", tint = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
        if (menu.chosen) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (menu.picks.size > 1) "− / + moves a meal between recipes. Lunch and dinner differ every day while no recipe has more than 7 meals."
                    else "One recipe covers all 14 meals — add another for variety.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (menu.picks.size < MealPrep.MAX_PICKS) TextButton(onClick = onPickRecipes) { Text("+ Add") }
            }
        }
        DayGrid(state, week)
    }

    // 2 — shopping.
    val shop = MealPrep.shoppingList(state.data.nutrition, weekDays, menu, edits)
    val ticked = state.data.shopChecks[week].orEmpty()
    var hideTicked by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🛒  Shopping list", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${shop.count { it.key in ticked }} / ${shop.size}", style = MaterialTheme.typography.labelLarge)
        }
        LinearProgressIndicator(
            progress = { if (shop.isEmpty()) 0f else shop.count { it.key in ticked }.toFloat() / shop.size },
            color = StatusColors.done, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
        )
        Text("Everything for the week by aisle, with your recipe changes. Tap to tick off. Cooked rice and chicken are " +
            "the cooked amounts; the week's fuel servings are included.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            FilterChip(selected = hideTicked, onClick = { hideTicked = !hideTicked }, label = { Text("Hide ticked") })
        }
        var dept: Dept? = null
        shop.filter { !hideTicked || it.key !in ticked }.forEach { item ->
            if (item.dept != dept) {
                dept = item.dept
                Text(item.dept.title.uppercase() + if (item.dept == Dept.SPICES) " · check the cupboard first" else "",
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
            }
            val done = item.key in ticked
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { actions.onToggleShop(week, item.key) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = if (done) "Got it" else "Not yet",
                    tint = if (done) StatusColors.done else MaterialTheme.colorScheme.outline, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.label, style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                    if (item.forRecipes.isNotEmpty() && !done) {
                        Text(item.forRecipes.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if (item.note.isNotEmpty() && !done) {
                        Text(item.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(item.amount, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(0.42f))
            }
        }
        if (hideTicked && shop.isNotEmpty() && shop.all { it.key in ticked }) {
            Text("✅ Got everything.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        }
    }

    // 3 — cooking.
    val cooked = state.data.cookChecks[week].orEmpty()
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("👩‍🍳  Cook", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${menu.batches.count { it.recipe.id in cooked }} / ${menu.batches.size} done", style = MaterialTheme.typography.labelLarge)
        }
        Text("Tap a recipe for a cooking view with the amounts already multiplied and steps you can tick off.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        menu.batches.forEach { b ->
            val done = b.recipe.id in cooked
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (done) StatusColors.done.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { cooking = b.recipe.id }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (b.portion == null) "🍳" else lookOf(b.recipe.style).emoji, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.recipe.title, style = MaterialTheme.typography.titleSmall)
                    Text("${batchText(b.batches)} · ${b.meals} ${if (b.portion == null) "breakfasts" else "meals"} · ${timeText(b.recipe)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    edits[b.recipe.id]?.note?.takeIf { it.isNotBlank() }?.let {
                        Text("📝 $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                    }
                }
                CheckIcon(done, if (done) "${b.recipe.title} cooked" else "Mark ${b.recipe.title} cooked") {
                    actions.onToggleCooked(week, b.recipe.id)
                }
            }
        }
        if (menu.batches.any { it.portion?.chickenGrams?.let { g -> g > 0 } == true }) {
            val g = menu.batches.sumOf { b -> (b.portion?.chickenGrams ?: 0) * b.meals }
            Text("Also: grill or bake about ${(g / MealPrep.OZ_G).roundToInt()} oz (cooked) of plain chicken breast to portion " +
                "with the meals that list it.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
        }
        if (menu.batches.any { (it.portion?.riceGrams ?: 0) > 0 }) {
            val cups = menu.batches.sumOf { b -> (b.portion?.riceGrams ?: 0) * b.meals } / MealPrep.RICE_CUP_G.toDouble()
            Text("Also: cook rice — ${amountText(cups)} cups cooked in all (about 1 cup dry makes 3 cooked).",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        Text("Storing a week of meals", style = MaterialTheme.typography.titleSmall)
        Text(Nutrition.PREP_STORAGE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    cooking?.let { id ->
        menu.batches.firstOrNull { it.recipe.id == id }?.let { b ->
            CookDialog(b, state, week, actions, onClose = { cooking = null })
        }
    }
}

private fun batchText(x: Double): String = if (x == 1.0) "1 batch" else "${amountText(x)} batches"

/** Which recipe is lunch and which is dinner on each day of the week. */
@Composable
private fun DayGrid(state: UiState, week: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    val menu = menuFor(state, week)
    TextButton(onClick = { open = !open }, modifier = Modifier.padding(top = 2.dp)) {
        Text(if (open) "Hide the week's meals" else "Show which meal is which day")
    }
    if (!open) return
    val days = state.schedule.days.filter { it.original.week == week }
    days.forEach { sd ->
        val l = menu.recipeFor(com.feidbo.marathon.core.MealSlot.LUNCH, sd.date.dayOfWeek)
        val d = menu.recipeFor(com.feidbo.marathon.core.MealSlot.DINNER, sd.date.dayOfWeek)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(sd.date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(40.dp))
            Text("${l?.let { lookOf(it.style).emoji + " " + it.title } ?: "—"}\n${d?.let { lookOf(it.style).emoji + " " + it.title } ?: "—"}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Full-screen cooking view for one batch. Keeps the screen on while it's open. */
@Composable
private fun CookDialog(b: PrepBatch, state: UiState, week: Int, actions: FoodActions, onClose: () -> Unit) {
    val r = b.recipe
    val edit = state.data.recipeEdits[r.id]
    val have = rememberSaveable(r.id, week, saver = stringListSaver) { mutableStateListOf() }
    val steps = rememberSaveable(r.id, week, saver = stringListSaver) { mutableStateListOf() }
    var editing by rememberSaveable { mutableStateOf(false) }
    val cooked = r.id in state.data.cookChecks[week].orEmpty()

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(lookOf(r.style).band).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color(0xFF222222)) }
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleMedium, color = Color(0xFF222222), maxLines = 2)
                        Text("${batchText(b.batches)} · ${b.meals} ${if (b.portion == null) "breakfasts" else "meals"}",
                            style = MaterialTheme.typography.labelMedium, color = Color(0xFF3A3A3A))
                    }
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    edit?.note?.takeIf { it.isNotBlank() }?.let {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Text("📝 $it", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(12.dp))
                        }
                    }
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Ingredients × ${amountText(b.batches)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (b.portion != null) TextButton(onClick = { editing = true }) { Text("✎ Change") }
                        }
                        r.cookLines(edit).filter { !it.removed }.forEachIndexed { i, line ->
                            if (line.isHeading) {
                                Text(line.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp))
                                return@forEachIndexed
                            }
                            val key = "i$i"
                            val got = key in have
                            val scaled = line.amount?.let { unitAmount(it * b.batches, line.unit) }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .clickable { if (got) have.remove(key) else have.add(key) }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(if (got) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
                                    tint = if (got) StatusColors.done else MaterialTheme.colorScheme.outline, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        buildString {
                                            if (scaled != null) append(scaled).append("  ")
                                            append(line.item.ifBlank { line.text })
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (line.edited) FontWeight.SemiBold else null,
                                        color = if (got) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                                        textDecoration = if (got) TextDecoration.LineThrough else null,
                                    )
                                    if (b.batches != 1.0 || line.edited) {
                                        Text((if (line.edited) "your version · " else "") + "recipe: ${line.text}",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    SectionCard {
                        Text("Steps · tap when done", style = MaterialTheme.typography.titleSmall)
                        if (b.batches != 1.0) {
                            Text("Food Hero's directions are for one batch; use the multiplied amounts above, and a bigger pan or two.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        r.steps.forEachIndexed { i, step ->
                            val key = "s$i"
                            val done = key in steps
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (done) StatusColors.done.copy(alpha = 0.08f) else Color.Transparent)
                                    .clickable { if (done) steps.remove(key) else steps.add(key) }.padding(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text("${i + 1}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                                    color = if (done) StatusColors.done else MaterialTheme.colorScheme.primary, modifier = Modifier.width(34.dp))
                                Text(step, style = MaterialTheme.typography.bodyLarge,
                                    color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (r.notes.isNotEmpty()) {
                            Text("Food Hero's notes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                            r.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    b.portion?.let { p ->
                        SectionCard {
                            Text("Portion it out", style = MaterialTheme.typography.titleSmall)
                            Text("${b.meals} containers, each: ${p.description}", style = MaterialTheme.typography.bodyMedium)
                            Text(macroLine(p.macros), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } ?: SectionCard {
                        Text("Portion it out", style = MaterialTheme.typography.titleSmall)
                        Text(Nutrition.breakfast.prep, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (cooked) {
                        OutlinedButton(onClick = { actions.onToggleCooked(week, r.id) }, modifier = Modifier.fillMaxWidth()) { Text("✓ Cooked — undo") }
                    } else {
                        Button(onClick = { actions.onToggleCooked(week, r.id); onClose() }, modifier = Modifier.fillMaxWidth()) { Text("Done — mark cooked") }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (editing) {
        RecipeDialog(
            r, edit, picked = true, timesPicked = 0,
            onToggle = { editing = false },
            onSave = { actions.onSaveEdit(r.id, it) },
            onClose = { editing = false },
            showPick = false,
        )
    }
}
