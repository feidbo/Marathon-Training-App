package com.feidbo.marathon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.Role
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

/** Which recipes the week uses, in one line, with a nudge to pick when it's still the default menu. */
@Composable
private fun WeekHeader(state: UiState, prep: PrepWeek, title: String, weekChips: @Composable () -> Unit, onPickRecipes: () -> Unit) {
    val menu = menuFor(state, prep.week)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        weekChips()
        Text(menu.picks.joinToString(" · ") { pk -> MealPrep.recipe(pk.recipeId)?.let { "${lookOf(it.style).emoji} ${it.title}" } ?: "" } +
            " · 🍳 breakfast muffins", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!menu.chosen) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("No recipes picked for this week yet, so this is the default menu.", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onPickRecipes) { Text("Pick") }
                }
            }
        }
    }
}

/** One shopping list for the week, by aisle, with the same ingredient added up across recipes. */
@Composable
internal fun ShopPage(state: UiState, prep: PrepWeek, actions: FoodActions, weekChips: @Composable () -> Unit, onPickRecipes: () -> Unit) {
    val week = prep.week
    val menu = menuFor(state, week)
    val weekDays = state.schedule.days.filter { it.original.week == week }.map { it.day }
    val shop = MealPrep.shoppingList(weekDays, menu, state.data.recipeEdits)
    val ticked = state.data.shopChecks[week].orEmpty()
    var hideTicked by rememberSaveable { mutableStateOf(false) }

    WeekHeader(state, prep, if (prep.isNext) "Shopping for next week" else "Shopping for this week", weekChips, onPickRecipes)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🛒  ${shop.count { it.key in ticked }} of ${shop.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilterChip(selected = hideTicked, onClick = { hideTicked = !hideTicked }, label = { Text("Hide ticked") })
        }
        LinearProgressIndicator(
            progress = { if (shop.isEmpty()) 0f else shop.count { it.key in ticked }.toFloat() / shop.size },
            color = StatusColors.done, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
        )
        Text("Everything for the week's cook, with your recipe changes. The same ingredient is added up across recipes.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).toggleable(done, role = Role.Checkbox) { actions.onToggleShop(week, item.key) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
                    tint = if (done) StatusColors.done else MaterialTheme.colorScheme.outline, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.label, style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                        color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                    if (!done && item.forRecipes.isNotEmpty()) {
                        Text(item.forRecipes.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!done && item.note.isNotEmpty()) {
                        Text(item.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(item.amount, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(0.4f))
            }
        }
        if (hideTicked && shop.isNotEmpty() && shop.all { it.key in ticked }) {
            Text("✅ Got everything.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Prep day: each batch to cook (tap for the cooking view), the plain chicken and rice, and storing the week. */
@Composable
internal fun CookPage(state: UiState, prep: PrepWeek, actions: FoodActions, weekChips: @Composable () -> Unit, onPickRecipes: () -> Unit) {
    val week = prep.week
    val menu = menuFor(state, week)
    val edits = state.data.recipeEdits
    val cooked = state.data.cookChecks[week].orEmpty()
    var cooking by rememberSaveable { mutableStateOf<String?>(null) }

    WeekHeader(state, prep, if (prep.isNext) "Cooking for next week" else "Cooking for this week", weekChips, onPickRecipes)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("👩‍🍳  ${menu.batches.count { it.recipe.id in cooked }} of ${menu.batches.size} cooked", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f))
        }
        Text("Tap a recipe for the cooking view: amounts already multiplied, steps to tick off, screen kept on.",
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
        menu.batches.forEachIndexed { i, b ->
            val p = b.portion ?: return@forEachIndexed
            val top = p.topUp ?: return@forEachIndexed
            if (p.topUpUnits <= 0) return@forEachIndexed
            Text("Also for ${b.recipe.title}: ${top.text(p.topUpUnits * b.meals)} for protein. Cook it with the recipe's own, " +
                "then give each of its ${b.meals} containers ${top.text(p.topUpUnits).replace(" more ", " of ")}. It's in the " +
                "${top.name} on your shopping list.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = if (i == 0) 10.dp else 4.dp))
        }
        val riceG = menu.batches.sumOf { b -> (b.portion?.riceGrams ?: 0) * b.meals }
        if (riceG > 0) {
            Text("Also: cook rice — ${amountText(riceG / MealPrep.RICE_CUP_G.toDouble())} cups cooked in all (one cup per meal that lists it).",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        DayGrid(state, week)
    }
    SectionCard {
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
                Row(Modifier.fillMaxWidth().background(lookOf(r.style).shown()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                        Text("${batchText(b.batches)} · ${b.meals} ${if (b.portion == null) "breakfasts" else "meals"}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    .toggleable(got, role = Role.Checkbox) { if (got) have.remove(key) else have.add(key) }.padding(vertical = 5.dp),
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
                        b.portion?.takeIf { it.topUpUnits > 0 }?.let { p ->
                            val top = p.topUp!!
                            val got = "top" in have
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .toggleable(got, role = Role.Checkbox) { if (got) have.remove("top") else have.add("top") }.padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(if (got) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
                                    tint = if (got) StatusColors.done else MaterialTheme.colorScheme.outline, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("＋ ${top.text(p.topUpUnits * b.meals)}", style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (got) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                                        textDecoration = if (got) TextDecoration.LineThrough else null)
                                    Text("Not in the recipe: extra for protein. Cook it with the recipe's own, then give each of the " +
                                        "${b.meals} containers ${top.text(p.topUpUnits).replace(" more ", " of ")}.",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    SectionCard {
                        Text("Steps · tap when done", style = MaterialTheme.typography.titleSmall)
                        if (b.batches != 1.0) {
                            Text("The recipe's directions are for one batch; use the multiplied amounts above, and a bigger pan or two.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        r.steps.forEachIndexed { i, step ->
                            val key = "s$i"
                            val done = key in steps
                            Row(
                                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (done) StatusColors.done.copy(alpha = 0.08f) else Color.Transparent)
                                    .toggleable(done, role = Role.Checkbox) { if (done) steps.remove(key) else steps.add(key) }.padding(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text("${i + 1}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                                    color = if (done) StatusColors.done else MaterialTheme.colorScheme.primary, modifier = Modifier.width(34.dp))
                                Text(step, style = MaterialTheme.typography.bodyLarge,
                                    color = if (done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (r.notes.isNotEmpty()) {
                            Text("Notes from ${r.source.title}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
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
