package com.feidbo.marathon.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.feidbo.marathon.core.CookLine
import com.feidbo.marathon.core.Dept
import com.feidbo.marathon.core.IngredientEdit
import com.feidbo.marathon.core.MealPrep
import com.feidbo.marathon.core.Recipe
import com.feidbo.marathon.core.RecipeEdit
import com.feidbo.marathon.core.RecipeIngredient
import com.feidbo.marathon.core.cookLines
import com.feidbo.marathon.core.formatMiles
import com.feidbo.marathon.core.unitAmount
import com.feidbo.marathon.ui.theme.StatusColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The "new this week" filter on the deck (not a cuisine). */
private const val NEW = "🆕"

/** Look of each recipe group on the deck. */
internal data class StyleLook(val emoji: String, val band: Color)

/** The cuisine colour behind a recipe's title; in the dark theme only a hint of it, so it doesn't glare. */
@Composable
internal fun StyleLook.shown(): Color {
    val surface = MaterialTheme.colorScheme.surface
    return if (surface.luminance() < 0.5f) androidx.compose.ui.graphics.lerp(surface, band, 0.18f) else band
}

internal fun lookOf(style: String): StyleLook = when (style) {
    "Tex-Mex & Latin" -> StyleLook("🌮", Color(0xFFFFE1D2))
    "Asian-style" -> StyleLook("🥢", Color(0xFFDDF0D5))
    "Roasted & baked" -> StyleLook("🍗", Color(0xFFFFEFC2))
    "Pasta & comfort" -> StyleLook("🍝", Color(0xFFF1DDF3))
    "Soups" -> StyleLook("🍲", Color(0xFFD9E9F7))
    else -> StyleLook("🍽️", Color(0xFFE8E8E8))
}

/** "15 minutes" → 15..15, "20 to 30 minutes" → 20..30, "6 to 8 hours" → 360..480, "1 hour" → 60..60. */
internal fun minutesRange(s: String): IntRange? {
    val m = Regex("""(\d+)(?:\s*(?:to|-|–)\s*(\d+))?\s*(minute|min|hour)""").find(s) ?: return null
    val k = if (m.groupValues[3] == "hour") 60 else 1
    val lo = m.groupValues[1].toInt() * k
    val hi = (m.groupValues[2].toIntOrNull() ?: m.groupValues[1].toInt()) * k
    return lo..hi
}

/** Total time as the card shows it: "45 min", "50–60 min", "1 h 40 min", "6–8 h". */
internal fun timeText(r: Recipe): String {
    val parts = listOf(r.prep, r.cook).mapNotNull { minutesRange(it) }
    if (parts.isEmpty()) return listOf(r.prep, r.cook).filter { it.isNotBlank() }.joinToString(" + ")
    val lo = parts.sumOf { it.first }
    val hi = parts.sumOf { it.last }
    fun one(m: Int) = if (m < 90) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"
    return when {
        lo == hi -> one(lo)
        hi >= 120 -> "${amountTextHours(lo)}–${amountTextHours(hi)} h"
        hi < 90 -> "$lo–$hi min"
        else -> "${one(lo)} – ${one(hi)}"
    }
}

/** 365 → "6", rounded to the nearest half hour, for long slow-cooker times. */
private fun amountTextHours(m: Int): String = com.feidbo.marathon.core.amountText(Math.round(m / 30.0) / 2.0)

/** The main things to buy, for the card: meat, vegetables, beans, grains — not spices. */
private fun keyIngredients(r: Recipe): String = r.ingredients
    .filter { it.dept != null && it.dept != Dept.SPICES && it.item.isNotBlank() }
    .map { it.item.substringBefore(" (").lowercase() }
    .distinct().take(7).joinToString(" · ")

/** "⏱ 45 min · makes 8 cups" (time left out when the recipe doesn't give one). */
private fun timeAndYield(r: Recipe): String =
    listOfNotNull(timeText(r).takeIf { it.isNotBlank() }?.let { "⏱ $it" }, "makes ${r.makes.lowercase()}").joinToString(" · ")

/** Weeks before [week] whose prep included the recipe. */
private fun timesPicked(state: UiState, id: String, week: Int): Int =
    state.data.prepPicks.count { (w, picks) -> w < week && picks.any { it.recipeId == id } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipesPage(state: UiState, prep: PrepWeek, actions: FoodActions, weekChips: @Composable () -> Unit, onDone: () -> Unit) {
    val week = prep.week
    val picks = state.data.prepPicks[week].orEmpty()
    val pickedIds = picks.map { it.recipeId }.toSet()
    var style by rememberSaveable { mutableStateOf<String?>(null) }   // a cuisine, NEW, or null for all
    var listMode by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    // This session's skips (to the back of the deck) and the swipe history for Undo.
    val skipped = rememberSaveable(week, saver = stringListSaver) { mutableStateListOf() }
    val history = rememberSaveable(week, saver = stringListSaver) { mutableStateListOf() }

    fun add(id: String): Boolean {
        val ok = actions.onAddPick(week, id)
        message = when {
            ok -> null
            id in pickedIds -> null
            else -> "Four recipes is the most for one prep session — remove one below to add another."
        }
        if (ok) history.add("add:$id")
        return ok
    }

    // New recipes join the deck each week; this week's come first, and ones you had in the last two weeks go last.
    val newIds = MealPrep.newIn(week).map { it.id }.toSet()
    val recent = (1..2).flatMap { state.data.prepPicks[week - it].orEmpty().map { p -> p.recipeId } }.toSet()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (prep.isNext) "Next week's lunches & dinners" else "This week's lunches & dinners",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${picks.size}/${MealPrep.MAX_PICKS} picked", style = MaterialTheme.typography.labelLarge,
                color = if (picks.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else com.feidbo.marathon.ui.theme.StatusText.good)
        }
        weekChips()
        // One scrolling row: list/swipe toggle, then the cuisines.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = listMode, onClick = { listMode = !listMode },
                label = { Text("☰ List", maxLines = 1) })
            VerticalDivider(Modifier.height(24.dp))
            FilterChip(selected = style == null, onClick = { style = null }, label = { Text("All", maxLines = 1) })
            if (newIds.isNotEmpty()) {
                FilterChip(selected = style == NEW, onClick = { style = if (style == NEW) null else NEW },
                    label = { Text("🆕 New (${newIds.size})", maxLines = 1) })
            }
            MealPrep.styles.forEach { s ->
                FilterChip(selected = style == s, onClick = { style = if (style == s) null else s },
                    label = { Text("${lookOf(s).emoji} $s", maxLines = 1) })
            }
        }
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = StatusColors.warn) }
    if (newIds.isNotEmpty() && style == null) {
        Text("🆕 ${newIds.size} new recipe${if (newIds.size > 1) "s" else ""} this week — first in the deck.",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }

    val inStyle = MealPrep.deck(week).filter { style == null || (style == NEW && it.id in newIds) || it.style == style }
    if (listMode) {
        inStyle.sortedWith(compareBy({ it.id !in newIds }, { it.title })).forEach { r ->
            RecipeListRow(r, state.data.recipeEdits[r.id], r.id in pickedIds, isNew = r.id in newIds,
                onOpen = { open = r.id },
                onToggle = { if (r.id in pickedIds) actions.onRemovePick(week, r.id) else add(r.id) })
        }
    } else {
        // A different order each week, so the same recipes don't always come first: new ones first, ones you had in
        // the last two weeks last. Skips go to the back.
        val order = inStyle.shuffled(kotlin.random.Random(week * 7919L))
            .sortedBy { if (it.id in newIds) 0 else if (it.id in recent) 2 else 1 }
            .filter { it.id !in pickedIds }
            .sortedBy { skipped.indexOf(it.id) }
        val fresh = order.filter { it.id !in skipped }
        val top = fresh.firstOrNull()
        if (top == null) {
            SectionCard {
                Text(if (order.isEmpty()) "Every recipe here is already in your prep." else "That's the whole deck.",
                    style = MaterialTheme.typography.titleMedium)
                if (order.isNotEmpty()) {
                    Text("You skipped ${order.size}. Go round again, or open All recipes.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { skipped.clear() }, modifier = Modifier.padding(top = 8.dp)) { Text("Go round again") }
                }
            }
        } else {
            SwipeDeck(
                top = top, next = fresh.getOrNull(1), state = state, week = week,
                full = picks.size >= MealPrep.MAX_PICKS,
                onAdd = { add(top.id) },
                onSkip = { skipped.remove(top.id); skipped.add(top.id); history.add("skip:${top.id}"); message = null },
                onOpen = { open = top.id },
                canUndo = history.isNotEmpty(),
                onUndo = {
                    val last = history.removeAt(history.lastIndex)
                    val id = last.substringAfter(':')
                    if (last.startsWith("add:")) actions.onRemovePick(week, id) else skipped.remove(id)
                    message = null
                },
                left = fresh.size,
            )
        }
    }

    SectionCard {
        PicksTray(picks, prep.week, actions, onOpen = { open = it }, onDone = onDone)
    }

    open?.let { id ->
        MealPrep.recipe(id)?.let { r ->
            RecipeDialog(
                r, state.data.recipeEdits[r.id], picked = r.id in pickedIds,
                timesPicked = timesPicked(state, r.id, week),
                onToggle = { if (r.id in pickedIds) actions.onRemovePick(week, r.id) else add(r.id) },
                onSave = { actions.onSaveEdit(r.id, it) },
                onClose = { open = null },
            )
        }
    }
}

/** The picks so far, with how many of the 14 meals each covers. */
@Composable
private fun PicksTray(picks: List<com.feidbo.marathon.core.PrepPick>, week: Int, actions: FoodActions, onOpen: (String) -> Unit, onDone: () -> Unit) {
    Text("In your prep", style = MaterialTheme.typography.titleSmall)
    if (picks.isEmpty()) {
        Text("Nothing yet. Swipe right on 2–3 recipes; they share the week's 14 lunches and dinners. Until you pick, the " +
            "week uses the default menu.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        return
    }
    picks.forEach { pk ->
        val r = MealPrep.recipe(pk.recipeId) ?: return@forEach
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lookOf(r.style).emoji, modifier = Modifier.padding(end = 6.dp))
            Text(r.title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).clickable { onOpen(r.id) }, maxLines = 2)
            if (picks.size > 1) {
                IconButton(onClick = { actions.onAdjustPick(week, r.id, -1) }, enabled = pk.meals > 1, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Remove, contentDescription = "One meal fewer of ${r.title}")
                }
            }
            Text("${pk.meals}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (picks.size > 1) {
                IconButton(onClick = { actions.onAdjustPick(week, r.id, +1) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = "One meal more of ${r.title}")
                }
            } else Text(" meals", style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { actions.onRemovePick(week, r.id) }) {
                Icon(Icons.Filled.Close, contentDescription = "Remove ${r.title}", tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
    Text(if (picks.size > 1) "Meals each, of the week's 14 lunches & dinners: − / + moves one between recipes. Lunch and dinner " +
        "differ every day while no recipe has more than 7." else "One recipe covers all 14 meals — add another for variety.",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("🛒  Shopping list →") }
}

@Composable
private fun SwipeDeck(
    top: Recipe,
    next: Recipe?,
    state: UiState,
    week: Int,
    full: Boolean,
    onAdd: () -> Boolean,
    onSkip: () -> Unit,
    onOpen: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    left: Int,
) {
    val scope = rememberCoroutineScope()
    val offset = remember(top.id) { Animatable(0f) }
    var widthPx by remember { mutableStateOf(1000f) }
    val threshold = widthPx * 0.28f

    fun fling(right: Boolean) = scope.launch {
        if (right && full) { onAdd(); offset.animateTo(0f, spring()); return@launch }
        offset.animateTo(if (right) widthPx * 1.4f else -widthPx * 1.4f, tween(220))
        if (right) { if (!onAdd()) offset.snapTo(0f) } else onSkip()
    }

    Box(Modifier.fillMaxWidth()) {
        // The next card's edge peeks out behind, so it feels like a deck.
        if (next != null) {
            Card(
                Modifier.matchParentSize().padding(horizontal = 14.dp).offset(y = 10.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = lookOf(next.style).band),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {}
        }
        RecipeCard(
            top, state, week,
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    widthPx = size.width.coerceAtLeast(1f)
                    translationX = offset.value
                    rotationZ = offset.value / widthPx * 12f
                }
                .pointerInput(top.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                offset.value > threshold -> fling(true)
                                offset.value < -threshold -> fling(false)
                                else -> scope.launch { offset.animateTo(0f, spring()) }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { offset.snapTo(offset.value + drag) }
                    }
                }
                .clickable(onClick = onOpen),
            swipe = offset.value / threshold,
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(onClick = { fling(false) }, modifier = Modifier.size(64.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Icon(Icons.Filled.Close, contentDescription = "Skip", tint = StatusColors.warn, modifier = Modifier.size(32.dp))
        }
        IconButton(onClick = onUndo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
        FilledIconButton(onClick = { fling(true) }, modifier = Modifier.size(64.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = StatusColors.done)) {
            Icon(Icons.Filled.Check, contentDescription = "Add to prep", tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
    Text("Swipe → add · ← skip · tap for the full recipe & to edit · $left left", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeCard(r: Recipe, state: UiState, week: Int, modifier: Modifier, swipe: Float = 0f) {
    val look = lookOf(r.style)
    val portion = MealPrep.portion(r)
    val m = portion.macros
    val edit = state.data.recipeEdits[r.id]
    val times = timesPicked(state, r.id, week)
    Card(
        modifier, shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Box {
            Column {
                Box(Modifier.fillMaxWidth().background(look.shown()).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(look.emoji, style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(r.style.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                            Text(timeAndYield(r), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("${m.kcal.roundToInt()} kcal", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Pill("${m.protein.roundToInt()} g protein", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Pill("${m.carbs.roundToInt()} g carbs", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        Pill("${m.fat.roundToInt()} g fat", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Your meal: ${portion.description}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(keyIngredients(r), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val badges = listOfNotNull(
                        if (r.deckWeek == week && r.deckWeek > 0) "🆕 New this week" else null,
                        if (times > 0) "🔁 Picked ${times}× before" else null,
                        if (edit?.changesIngredients == true) "✎ Your version" else null,
                        if (edit?.note?.isNotBlank() == true) "📝 ${edit.note.take(60)}${if (edit.note.length > 60) "…" else ""}" else null,
                    )
                    badges.forEach { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                    Text("${r.source.title} · ${r.source.university}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // ADD / SKIP stamp while dragging.
            if (abs(swipe) > 0.15f) {
                val add = swipe > 0
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Transparent,
                    border = BorderStroke(3.dp, if (add) StatusColors.done else StatusColors.warn),
                    modifier = Modifier.align(if (add) Alignment.TopStart else Alignment.TopEnd).padding(18.dp)
                        .graphicsLayer { alpha = abs(swipe).coerceAtMost(1f); rotationZ = if (add) -12f else 12f },
                ) {
                    Text(if (add) "ADD" else "SKIP", color = if (add) StatusColors.done else StatusColors.warn,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun RecipeListRow(r: Recipe, edit: RecipeEdit?, picked: Boolean, isNew: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val m = MealPrep.portion(r).macros
    SectionCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lookOf(r.style).emoji, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text((if (isNew) "🆕 " else "") + r.title, style = MaterialTheme.typography.titleSmall)
                Text(listOf("${m.kcal.roundToInt()} kcal", "${m.protein.roundToInt()} g protein", timeText(r), r.source.title)
                    .filter { it.isNotBlank() }.joinToString(" · ") +
                    (if (edit?.changesIngredients == true) " · ✎ yours" else "") + (if (edit?.note?.isNotBlank() == true) " · 📝" else ""),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (picked) {
                FilledIconButton(onClick = onToggle, colors = IconButtonDefaults.filledIconButtonColors(containerColor = StatusColors.done)) {
                    Icon(Icons.Filled.Check, contentDescription = "In your prep — tap to remove", tint = Color.White)
                }
            } else {
                IconButton(onClick = onToggle) { Icon(Icons.Filled.Add, contentDescription = "Add ${r.title} to your prep") }
            }
        }
    }
}

/**
 * The full recipe, full screen: your meal and its nutrition, the ingredients (tap ✎ to change one, add your own),
 * your notes, and the recipe's directions. Changes are saved for next time.
 */
@Composable
internal fun RecipeDialog(
    r: Recipe,
    saved: RecipeEdit?,
    picked: Boolean,
    timesPicked: Int,
    onToggle: () -> Unit,
    onSave: (RecipeEdit) -> Unit,
    onClose: () -> Unit,
    showPick: Boolean = true,
) {
    var edit by remember(r.id) { mutableStateOf(saved ?: RecipeEdit()) }
    var note by rememberSaveable(r.id) { mutableStateOf(saved?.note.orEmpty()) }
    var editing by rememberSaveable(r.id) { mutableStateOf<Int?>(null) }   // published line index; -1 = adding one
    fun save(e: RecipeEdit) { edit = e; onSave(e.copy(note = note.trim())) }
    // The note is saved when the recipe closes (and with any ingredient change).
    val latest by rememberUpdatedState {
        val final = edit.copy(note = note.trim())
        if (final != (saved ?: RecipeEdit())) onSave(final)
    }
    DisposableEffect(r.id) { onDispose { latest() } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(lookOf(r.style).shown()).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface) }
                    Text(r.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 2)
                    Text(lookOf(r.style).emoji, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(end = 12.dp))
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val portion = MealPrep.portion(r)
                    if (showPick) {
                        if (picked) OutlinedButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) { Text("✓ In your prep — tap to remove") }
                        else Button(onClick = onToggle, modifier = Modifier.fillMaxWidth()) { Text("Add to my prep") }
                    }
                    SectionCard {
                        Text("Your meal", style = MaterialTheme.typography.titleSmall)
                        Text(portion.description, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(macroLine(portion.macros), style = MaterialTheme.typography.bodySmall)
                        r.sideNote?.let { Text("Rice: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        portion.topUp?.takeIf { portion.topUpUnits > 0 }?.let { top ->
                            Text("The recipe alone is short of about ${MealPrep.MEAL_PROTEIN.roundToInt()} g of protein a meal, so each " +
                                "meal gets more of its own ${top.name} — cooked with the recipe's, and added into it on the shopping list.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (edit.changesIngredients) {
                            Text("Nutrition is ${r.source.title}'s label for the recipe as published — your ingredient changes aren't counted.",
                                style = MaterialTheme.typography.labelSmall, color = StatusColors.warn)
                        }
                        Text(listOfNotNull("Makes ${r.makes}", r.prep.takeIf { it.isNotBlank() }?.let { "prep $it" },
                            r.cook.takeIf { it.isNotBlank() }?.let { "cook $it" }, "label serving ${r.servingSize}",
                            if (timesPicked > 0) "picked ${timesPicked}× before" else null).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    SectionCard {
                        Text("📝 Your notes", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = note, onValueChange = { note = it },
                            placeholder = { Text("e.g. double the garlic; freezes well; use thighs") },
                            modifier = Modifier.fillMaxWidth(), minLines = 2,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        )
                        Text("Saved with the recipe and shown every time you pick or cook it.", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Ingredients", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (edit.changesIngredients) {
                                TextButton(onClick = { editing = null; save(RecipeEdit(note = note)) }) { Text("Reset to the original") }
                            }
                        }
                        Text("Tap ✎ to change an amount or swap an ingredient; your version goes on the shopping list.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        r.cookLines(edit).forEachIndexed { pos, line ->
                            val key = line.index ?: (1000 + pos)
                            if (editing == key) {
                                LineEditor(
                                    line,
                                    onDone = { e ->
                                        editing = null
                                        val idx = line.index
                                        if (idx != null) {
                                            val p = line.published!!
                                            val same = !e.removed && e.amount == p.amount && e.unit == p.unit && e.item == p.item
                                            save(edit.copy(lines = if (same) edit.lines - idx else edit.lines + (idx to e)))
                                        } else {
                                            val i = pos - r.ingredients.size
                                            val added = edit.added.toMutableList()
                                            if (e.removed) added.removeAt(i)
                                            else added[i] = RecipeIngredient(listOfNotNull(e.amount?.let { unitAmount(it, e.unit) }, e.item).joinToString(" "),
                                                e.amount, e.unit, e.item, added[i].dept)
                                            save(edit.copy(added = added))
                                        }
                                    },
                                    onCancel = { editing = null },
                                )
                            } else {
                                IngredientRow(line, onEdit = { editing = key }, onRestore = {
                                    line.index?.let { save(edit.copy(lines = edit.lines - it)) }
                                })
                            }
                        }
                        if (editing == -1) {
                            AddIngredient(onAdd = { ing -> editing = null; save(edit.copy(added = edit.added + ing)) }, onCancel = { editing = null })
                        } else {
                            TextButton(onClick = { editing = -1 }) {
                                Icon(Icons.Filled.Add, contentDescription = null); Spacer(Modifier.width(4.dp)); Text("Add an ingredient")
                            }
                        }
                    }

                    SectionCard {
                        Text("Directions", style = MaterialTheme.typography.titleSmall)
                        r.steps.forEachIndexed { i, step -> Text("${i + 1}. $step", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
                        if (r.notes.isNotEmpty()) {
                            Text("Notes from ${r.source.title}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                            r.notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall) }
                        }
                        Text("Recipe and nutrition label: ${r.source.title}, ${r.source.publisher} · ${r.url}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun IngredientRow(line: CookLine, onEdit: () -> Unit, onRestore: () -> Unit) {
    if (line.isHeading) {
        Text(line.text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        return
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onEdit).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                line.text,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    line.removed -> MaterialTheme.colorScheme.outline
                    line.edited -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                textDecoration = if (line.removed) TextDecoration.LineThrough else null,
                fontWeight = if (line.edited && !line.removed) FontWeight.SemiBold else null,
            )
            val pub = line.published
            if (line.edited && pub != null && !line.removed) {
                Text("Original: ${pub.line}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (line.published == null) {
                Text("Added by you", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (line.removed && line.index != null) TextButton(onClick = onRestore) { Text("Restore") }
        else Icon(Icons.Filled.Edit, contentDescription = "Change ${line.item}", tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp))
    }
}

private fun numberText(x: Double?): String = when {
    x == null -> ""
    x == Math.floor(x) -> x.toInt().toString()
    else -> formatMiles(x)
}

/** Change one ingredient: amount (with quick ×½ / ×2), unit, what it is — or leave it out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LineEditor(line: CookLine, onDone: (IngredientEdit) -> Unit, onCancel: () -> Unit) {
    var amount by remember(line) { mutableStateOf(numberText(line.amount)) }
    var unit by remember(line) { mutableStateOf(line.unit) }
    var item by remember(line) { mutableStateOf(line.item) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            line.published?.let { Text("Original: ${it.line}", style = MaterialTheme.typography.labelSmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField(amount, { amount = it }, "Amount", Modifier.weight(1f))
                OutlinedTextField(unit, { unit = it }, label = { Text("Unit") }, singleLine = true, modifier = Modifier.weight(1.2f))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("×½" to 0.5, "×1½" to 1.5, "×2" to 2.0).forEach { (label, k) ->
                    OutlinedButton(onClick = { amount.toDoubleOrNull()?.let { amount = numberText(Math.round(it * k * 8) / 8.0) } }) { Text(label) }
                }
            }
            OutlinedTextField(item, { item = it }, label = { Text("Ingredient") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { onDone(IngredientEdit(amount.toDoubleOrNull(), unit.trim(), item.trim().ifEmpty { line.item })) }) { Text("Save") }
                OutlinedButton(onClick = { onDone(IngredientEdit(line.amount, line.unit, line.item, removed = true)) }) {
                    Text(if (line.published == null) "Delete" else "Leave out")
                }
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddIngredient(onAdd: (RecipeIngredient) -> Unit, onCancel: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var item by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf(Dept.PRODUCE) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Add an ingredient", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberField(amount, { amount = it }, "Amount", Modifier.weight(1f))
                OutlinedTextField(unit, { unit = it }, label = { Text("Unit (cup, lb…)") }, singleLine = true, modifier = Modifier.weight(1.2f))
            }
            OutlinedTextField(item, { item = it }, label = { Text("Ingredient") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Text("Aisle", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Dept.entries.forEach { d -> FilterChip(selected = dept == d, onClick = { dept = d }, label = { Text(d.title) }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val a = amount.toDoubleOrNull()
                Button(enabled = item.isNotBlank(), onClick = {
                    onAdd(RecipeIngredient(listOfNotNull(a?.let { unitAmount(it, unit.trim()) }, item.trim()).joinToString(" "), a, unit.trim(), item.trim(), dept))
                }) { Text("Add") }
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}

/** Saves a list of strings across rotation and process death. */
internal val stringListSaver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { mutableStateListOf<String>().apply { addAll(it) } },
)
