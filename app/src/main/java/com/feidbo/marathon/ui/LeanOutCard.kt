package com.feidbo.marathon.ui

import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.feidbo.marathon.core.LeanOut
import com.feidbo.marathon.core.PlannedDay
import com.feidbo.marathon.core.WeighIn
import com.feidbo.marathon.core.fmt
import com.feidbo.marathon.ui.theme.StatusText

/**
 * Lean-out (your goal, Dec 19 2026): type in the morning weight from your scale, see this week's average against
 * last week's, the protein to eat today, and whether to eat a little more or less.
 */
@Composable
fun LeanOutCard(
    day: PlannedDay,
    weighIns: List<WeighIn>,
    goalLb: Double?,
    injured: Boolean,
    onWeighIn: (Int, Double) -> Unit,
    onClearWeighIn: (Int) -> Unit,
) {
    val todays = weighIns.firstOrNull { it.dayIndex == day.index }
    var editing by rememberSaveable(day.index) { mutableStateOf(false) }
    var text by rememberSaveable(day.index) { mutableStateOf("") }
    val trend = LeanOut.trend(weighIns, day.index)
    val advice = LeanOut.advice(trend, day, goalLb)
    var more by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Text("🔥 Lean-out · 1% a week", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        if (todays != null && !editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Weigh-in: ${fmt("%.1f", todays.lb)} lb", style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { text = fmt("%.1f", todays.lb); editing = true }) { Text("Edit") }
            }
        } else {
            val lb = text.toDoubleOrNull()?.takeIf { it in 80.0..400.0 }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(text, { text = it }, "Morning weight", Modifier.weight(1f), suffix = "lb")
                Button(onClick = { lb?.let { onWeighIn(day.index, it); editing = false } }, enabled = lb != null) { Text("Save") }
            }
            if (todays != null) {
                Row {
                    TextButton(onClick = { editing = false }) { Text("Cancel") }
                    TextButton(onClick = { onClearWeighIn(day.index); editing = false; text = "" }) { Text("Delete weigh-in") }
                }
            }
        }
        trend?.let { t ->
            Text(
                "7-day average ${fmt("%.1f", t.avgLb)} lb (${t.count} weigh-in${if (t.count == 1) "" else "s"})" +
                    (t.prevAvgLb?.let { " · last week ${fmt("%.1f", it)} lb" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(advice.text, style = MaterialTheme.typography.bodyMedium,
            color = when (advice.status) {
                LeanOut.Status.ON_TRACK, LeanOut.Status.GOAL_REACHED -> StatusText.good
                LeanOut.Status.SLOW, LeanOut.Status.FAST -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            })
        // The one line about the injury stays in view; the food lists and studies open on request.
        if (injured) {
            Text(
                "Injury mode: in male runners, eating too little for the training is linked to weaker bone and more " +
                    "bone stress injuries. If the foot isn't improving, ease toward 0.7% a week.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            )
        }
        MoreButton(more, "Protein, food and sleep tips") { more = !more }
        if (!more) return@SectionCard
        val weight = trend?.avgLb ?: weighIns.maxByOrNull { it.dayIndex }?.lb
        weight?.let { ProteinPlan(it) }
        val avg = trend?.avgLb
        Text(
            when {
                goalLb == null -> "Set a goal weight in Settings so the app knows when to stop the deficit."
                avg != null && avg > goalLb -> LeanOut.weeksToGoal(avg, goalLb)?.let { w ->
                    "Goal ${fmt("%.0f", goalLb)} lb: about $w week${if (w == 1) "" else "s"} at 1% a week. Judge the abs by the mirror and your waist too."
                } ?: ""
                else -> "Goal: ${fmt("%.0f", goalLb)} lb."
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Sleep counts: on the same diet, 8.5 hours in bed meant more of the weight lost was fat and less was lean mass " +
                "than 5.5 hours (Nedeltcheva 2010, a small two-week study).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (injured) {
            Text("Injury note: Kraus 2019; Haines 2023.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** How to actually reach the protein aim with ordinary food: four feedings, two of them the prepped meals. */
@Composable
private fun ProteinPlan(lb: Double) {
    val aim = LeanOut.proteinTarget(lb)
    val floor = LeanOut.proteinFloor(lb)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val mealP = com.feidbo.marathon.core.MealPrep.MEAL_PROTEIN.toInt()
    val mealK = com.feidbo.marathon.core.MealPrep.MEAL_KCAL.toInt()
    val b = com.feidbo.marathon.core.Nutrition.breakfast.macros
    fun kcal(n: Int) = "%,d".format(n)
    Spacer(Modifier.height(4.dp))
    Text("Protein: aim for about $aim g, at least $floor g", style = MaterialTheme.typography.titleSmall)
    Text("Your Food-tab meals already get there:", style = MaterialTheme.typography.bodySmall, color = muted)
    Text("Breakfast  ${b.protein.roundToInt()} g · ${b.kcal.roundToInt()} kcal: 2 quiche muffins + Greek yogurt with a scoop of protein",
        style = MaterialTheme.typography.bodyMedium)
    Text("Lunch  ≈ $mealP g · ≈ $mealK kcal: your prepped meal", style = MaterialTheme.typography.bodyMedium)
    Text("Dinner  ≈ $mealP g · ≈ $mealK kcal: your prepped meal", style = MaterialTheme.typography.bodyMedium)
    Text("Total ≈ ${LeanOut.mealsProtein()} g protein, ≈ ${kcal((LeanOut.mealsKcal() / 100.0).roundToInt() * 100)} kcal.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(4.dp))
    Text("Make it taste good. Each one adds:", style = MaterialTheme.typography.titleSmall)
    Text(LeanOut.addOns.joinToString("\n") { "• ${it.text}: +${it.kcal} kcal" + if (it.proteinG >= 2) ", +${it.proteinG} g protein" else "" } +
        "\n• Salt, pepper, hot sauce, cinnamon: next to nothing",
        style = MaterialTheme.typography.bodyMedium)
    Text("Missed a meal? " + LeanOut.backups.joinToString(", ") { "${it.text} (${it.proteinG} g, ${it.kcal} kcal)" }
        .replaceFirstChar { it.uppercase() } +
        ", or a protein shake (check the label).", style = MaterialTheme.typography.bodySmall, color = muted)
    Text(
        "Add-ons count toward the day: the weigh-in trend tells you if the total is right, and they're the first thing " +
            "to trim if the loss stalls. If a day goes sideways, $floor g (1.6 g per kg) still covers most of the " +
            "benefit: in a 49-trial review, protein above that added no more muscle with lifting (Morton 2018, not in a " +
            "diet). The extra up to $aim g is for the deficit (Hector & Phillips 2018).",
        style = MaterialTheme.typography.bodySmall, color = muted,
    )
}
