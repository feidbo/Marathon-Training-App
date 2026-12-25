package com.feidbo.marathon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.feidbo.marathon.core.FootCheck
import com.feidbo.marathon.core.Injury
import com.feidbo.marathon.core.InjuryAdvice
import com.feidbo.marathon.core.InjuryMode
import com.feidbo.marathon.core.InjuryPhase
import com.feidbo.marathon.core.PlannedDay
import com.feidbo.marathon.core.ScheduledDay
import com.feidbo.marathon.core.shortDate
import com.feidbo.marathon.ui.theme.StatusColors

/** What the injury card can change (Injury.kt). */
class InjuryActions(
    val onStart: (String) -> Unit,
    val onCheck: (FootCheck) -> Unit,
    val onStartLadder: (Boolean) -> Unit,
    val onCleared: (Boolean) -> Unit,
    val onWalkRun: (Int, Boolean, Double?) -> Unit,
    val onUndoWalkRun: (Int) -> Unit,
    val onToggleCross: (Int) -> Unit,
    val onEnd: () -> Unit,
) {
    companion object {
        val NONE = InjuryActions({}, {}, {}, {}, { _, _, _ -> }, {}, {}, {})
    }
}

private const val SEE_SOMEONE = "This app can't diagnose. See a doctor or physical therapist. Go soon if you can't walk " +
    "normally, it hurts at rest or at night, there's swelling, or one spot on the bone is sharply tender."
private const val CLINICIAN_FIRST = "If a clinician gives you a timeline, follow theirs. Some foot bones (the navicular, on " +
    "top of the midfoot, and the 5th metatarsal, on the outside edge) heal slowly and need their own plan."

/** A slim row to switch injury mode on. */
@Composable
fun InjuryOffRow(actions: InjuryActions) {
    var ask by rememberSaveable { mutableStateOf(false) }
    var area by rememberSaveable { mutableStateOf("") }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Turn on injury mode?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Running stops from today and run days become cross-training. A daily check-in counts pain-free " +
                        "days; after ${InjuryMode.PAIN_FREE_DAYS} in a row, a walk-run ladder brings running back. $SEE_SOMEONE")
                    OutlinedTextField(area, { area = it }, label = { Text("Where does it hurt?") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { ask = false; actions.onStart(area) }, enabled = area.isNotBlank()) { Text("Turn on") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } },
        )
    }
    TextButton(onClick = { ask = true }, modifier = Modifier.fillMaxWidth()) {
        Text("🦶  Pain when running? Turn on injury mode")
    }
}

/**
 * Injury mode for one day. [planDay] is the day as planned (before injury mode replaced the run); [isToday] days
 * take the walk-run; past days in the injury can still get a check-in or a cross-training tick.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InjuryCard(
    inj: Injury,
    planDay: PlannedDay,
    isToday: Boolean,
    isFuture: Boolean,
    blocked: Boolean,
    actions: InjuryActions,
) {
    val i = planDay.index
    val phase = InjuryMode.phase(inj)
    val ladder = InjuryMode.ladderState(inj)
    val streak = InjuryMode.painFreeStreak(inj, i)
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    var askLadder by rememberSaveable { mutableStateOf(false) }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("End injury mode now?") },
            text = {
                Text("Only if a doctor or physical therapist says you can run normally, or it wasn't an injury after all. " +
                    "The plan resumes today. The long-run rule caps your distances after the break, and hills, tempo and " +
                    "marathon-pace runs stay easy until your longest run is back to where it was.")
            },
            confirmButton = { TextButton(onClick = { confirmEnd = false; actions.onEnd() }) { Text("End it") } },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Keep it on") } },
        )
    }
    if (askLadder) LadderDialog(inj, onDismiss = { askLadder = false }, onStart = { askLadder = false; actions.onStartLadder(it) })

    SectionCard(container = MaterialTheme.colorScheme.tertiaryContainer) {
        Text("🦶 Injury mode · ${inj.area.ifBlank { "foot" }}", style = MaterialTheme.typography.titleMedium)
        Text(
            when (phase) {
                InjuryPhase.REST -> "Resting since ${shortDate(com.feidbo.marathon.core.Plan.start.plusDays(inj.startDay.toLong()))} · " +
                    if (streak >= InjuryMode.PAIN_FREE_DAYS) "$streak pain-free days ✓ (needed ${InjuryMode.PAIN_FREE_DAYS})"
                    else "$streak of ${InjuryMode.PAIN_FREE_DAYS} pain-free days"
                InjuryPhase.LADDER -> InjuryMode.ladder[ladder.level].let { l ->
                    "Return to running · " + (if (l.isWalk) "walking test" else "level ${l.number} of ${InjuryMode.ladder.size - 1}") +
                        " · session ${ladder.doneAtLevel + 1} of ${l.repeats}"
                }
                InjuryPhase.READY -> "Return-to-run ladder done ✓"
            },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
        LinearProgressIndicator(
            progress = {
                when (phase) {
                    InjuryPhase.REST -> (streak.toFloat() / InjuryMode.PAIN_FREE_DAYS).coerceAtMost(1f)
                    InjuryPhase.LADDER -> ladder.level.toFloat() / InjuryMode.ladder.size
                    InjuryPhase.READY -> 1f
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(6.dp).clip(RoundedCornerShape(50)),
            color = StatusColors.done, trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        if (isFuture) {
            Text("Running is paused. What to do each day comes from that morning's check-in.", style = MaterialTheme.typography.bodyMedium)
            return@SectionCard
        }

        // ---- Check-in
        CheckIn(inj, i, isToday, actions)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        // ---- What to do
        val advice = InjuryMode.advice(inj, planDay, blocked)
        // "Check in first" would only repeat the form above it.
        if (advice.kind != InjuryAdvice.Kind.CHECK_IN) {
            Text(advice.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(advice.detail, style = MaterialTheme.typography.bodyMedium)
        }
        when (advice.kind) {
            InjuryAdvice.Kind.CROSS_TRAIN -> {
                val done = i in inj.crossDays
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (done) "Cross-training done" else "Did it, pain-free?", style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f))
                    IconButton(onClick = { actions.onToggleCross(i) }) {
                        Icon(
                            if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = if (done) "Cross-training done" else "Mark cross-training done",
                            tint = if (done) StatusColors.done else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }
            InjuryAdvice.Kind.WALK_RUN -> if (isToday) {
                var miles by rememberSaveable(i) { mutableStateOf("") }
                val walk = advice.level?.isWalk == true
                if (!walk) OutlinedTextField(
                    miles, { miles = it }, label = { Text("Miles (optional, from your watch)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = { actions.onWalkRun(i, true, miles.toDoubleOrNull()?.takeIf { it in 0.0..10.0 }) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (walk) "Walked it — no pain" else "Done — no pain")
                }
                OutlinedButton(onClick = { actions.onWalkRun(i, false, miles.toDoubleOrNull()?.takeIf { it in 0.0..10.0 }) }, modifier = Modifier.fillMaxWidth()) {
                    Text("It hurt (I stopped)")
                }
                Text("Tomorrow's check-in counts too: pain the next day means the ladder steps back.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            InjuryAdvice.Kind.SESSION_DONE -> TextButton(onClick = { actions.onUndoWalkRun(i) }) { Text("Undo") }
            InjuryAdvice.Kind.READY -> Button(onClick = { actions.onEnd() }, modifier = Modifier.fillMaxWidth()) { Text("Back to the plan") }
            else -> Unit
        }

        if (phase == InjuryPhase.REST) {
            Spacer(Modifier.height(6.dp))
            when {
                InjuryMode.canStartLadder(inj, i) && isToday -> Button(onClick = { askLadder = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Start the return-to-run ladder")
                }
                streak >= InjuryMode.PAIN_FREE_DAYS && inj.everTender && !inj.cleared -> Text(
                    "${InjuryMode.PAIN_FREE_DAYS} pain-free days ✓ — but you reported a tender spot on the bone. That can be a " +
                        "bone stress injury: get it examined, and start running only once a doctor or physical therapist OKs it.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                )
                isToday && streak >= InjuryMode.PAIN_FREE_DAYS && inj.checkOn(i) == null -> Text(
                    "Save this morning's check-in first. If it's pain-free, you can start the return-to-run ladder.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> Text(
                    "Running comes back after ${InjuryMode.PAIN_FREE_DAYS} pain-free days in a row (0/10 walking around, no " +
                        "tender spot), with a walk-run ladder on alternate days.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (phase == InjuryPhase.LADDER && ladder.stepBacks > 0) {
            Text("Stepped back ${ladder.stepBacks} time${if (ladder.stepBacks == 1) "" else "s"} after pain. If it keeps hurting, " +
                "stop the ladder and get it checked.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(6.dp))
        Text(SEE_SOMEONE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Opens by itself when a tender spot means the doctor's OK is what running waits for.
        val waitsForDoctor = inj.everTender && !inj.cleared
        var more by rememberSaveable { mutableStateOf(waitsForDoctor) }
        MoreButton(more, "Doctor's OK, end injury mode") { more = !more }
        if (!more) return@SectionCard
        Text(CLINICIAN_FIRST, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(inj.cleared, { actions.onCleared(it) })
                Text("A doctor or PT has OK'd running", style = MaterialTheme.typography.bodySmall)
            }
            if (phase != InjuryPhase.READY && isToday) TextButton(onClick = { confirmEnd = true }) { Text("End injury mode") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckIn(inj: Injury, dayIndex: Int, isToday: Boolean, actions: InjuryActions) {
    val existing = inj.checkOn(dayIndex)
    var editing by rememberSaveable(dayIndex) { mutableStateOf(existing == null) }
    if (existing != null && !editing) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (existing.painFree) "✅ " else "⚠️ ") + "${if (isToday) "Today's" else "This day's"} check-in: " + InjuryMode.describe(existing),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { editing = true }) { Text("Edit") }
        }
        return
    }
    var pain by rememberSaveable(dayIndex) { mutableStateOf(existing?.pain ?: -1) }
    var tender by rememberSaveable(dayIndex) { mutableStateOf<Boolean?>(existing?.tender) }
    var note by rememberSaveable(dayIndex) { mutableStateOf(existing?.note ?: "") }
    Text(if (isToday) "Morning check-in" else "Check-in for this day", style = MaterialTheme.typography.titleSmall)
    Text("Foot pain walking around ${if (isToday) "today" else "that day"} (0 = none, 10 = worst)", style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0..10).forEach { n -> FilterChip(selected = pain == n, onClick = { pain = n }, label = { Text("$n") }) }
    }
    Text("Press along the bones where it hurts. Is one spot sharply tender?", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = tender == false, onClick = { tender = false }, label = { Text("No") })
        FilterChip(selected = tender == true, onClick = { tender = true }, label = { Text("Yes, one spot") })
    }
    OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = { actions.onCheck(FootCheck(dayIndex, pain, tender == true, note.trim())); editing = false },
            enabled = pain >= 0 && tender != null,
        ) { Text("Save check-in") }
        if (existing != null) TextButton(onClick = { editing = false }) { Text("Cancel") }
    }
}

@Composable
private fun LadderDialog(inj: Injury, onDismiss: () -> Unit, onStart: (Boolean) -> Unit) {
    var cleared by rememberSaveable { mutableStateOf(inj.cleared) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start the return-to-run ladder?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${InjuryMode.PAIN_FREE_DAYS} pain-free days ✓. First a ${com.feidbo.marathon.core.LadderLevel.WALK_TEST_MIN}-minute walk, " +
                    "then walk-runs on alternate days, each level twice:")
                InjuryMode.ladder.drop(1).forEach { l ->
                    Text("${l.number}. ${l.short}", style = MaterialTheme.typography.bodySmall)
                }
                Text("Easy pace, flat ground. Any pain during, after or the next day: rest until it's gone, then drop a level. " +
                    CLINICIAN_FIRST, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(cleared, { cleared = it })
                    Text("A doctor or PT has examined it and OK'd running", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(cleared) }) { Text("Start") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not yet") } },
    )
}
