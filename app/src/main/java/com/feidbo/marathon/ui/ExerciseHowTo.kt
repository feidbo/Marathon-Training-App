package com.feidbo.marathon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.feidbo.marathon.core.Exercise
import com.feidbo.marathon.core.Exercises

/** Numbered how-to steps. */
@Composable
fun HowToSteps(steps: List<String>) {
    steps.forEachIndexed { i, s ->
        Row(Modifier.padding(top = 6.dp)) {
            Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
            Text(s, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Form cues, with the reminder for the counterweighted pull-up machine. */
@Composable
fun FormCues(ex: Exercise) {
    ex.cues.forEach { Text("✓ $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
    if (ex.inverted) {
        Text("Remember: on this machine, LESS counterweight = harder. Progress by lowering it.",
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * Everything needed to do an exercise, for the strength log (opened from "How to do it" on each exercise):
 * the moving illustration, equipment, steps (the bodyweight version's when that's chosen), form cues and why.
 */
@Composable
fun ExerciseHowTo(ex: Exercise, bodyweight: Boolean, modifier: Modifier = Modifier) {
    val bw = bodyweight && ex.bodyweightName != null
    Surface(
        modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ExerciseIllustration(
                if (bw && ex.id == Exercises.singleLegRdl.id) SLIDING_LEG_CURL else ex.id,
                Modifier.fillMaxWidth().widthIn(max = 360.dp).align(Alignment.CenterHorizontally),
            )
            Text(if (bw) "Bodyweight version: ${ex.bodyweightName}" else "Equipment: ${ex.machine}",
                style = MaterialTheme.typography.bodyMedium)
            Text("Works: ${ex.muscles}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("How to do it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
            HowToSteps(if (bw) ex.bodyweightSteps else ex.steps)
            if (ex.cues.isNotEmpty() || ex.inverted) {
                Text("Form cues", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                FormCues(ex)
            }
            if (ex.why.isNotEmpty()) {
                Text("Why it's in your plan", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Text(ex.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
