@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.thehhr.form.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thehhr.form.FormStore
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.WorkoutSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Finished-workout sheet: slides up when a workout with logged sets ends; Done, a drag down or back closes it. */
@Composable
fun WorkoutSummarySheet(vm: FormStore, s: WorkoutSummary) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val units = vm.data.prefs.units
    val sets = s.logs.sumOf(::setCount)
    val volume = s.logs.sumOf(WorkoutLogic::volume)
    val reps = s.logs.filter { !it.timed }.sumOf { it.setReps?.sum() ?: ((it.sets ?: 0) * (it.reps ?: 0)) }
    // The badge pops in with a bouncy spring while the numbers count up once.
    val pop = remember(s) { Animatable(0f) }
    val count = remember(s) { Animatable(0f) }
    LaunchedEffect(s) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
        delay(250)
        count.animateTo(1f, tween(1100, easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)))
    }
    val p = { count.value }
    FormSheet(onDismissRequest = { vm.finished = null }, sheetState = state) {
        // Scrolls on short screens or with large text, so Done is never cut off. The scroll clips, so the top padding
        // leaves room for the badge's spring overshoot (~20%, about 11 dp above it), which was cut off flat.
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Same green cookie as a finished exercise's badge, larger.
            Box(
                Modifier.size(104.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (1f - pop.value) * -90f }
                    .clip(MaterialShapes.Cookie9Sided.toShape()).background(FormColors.Positive),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.surface) }
            Spacer(Modifier.height(24.dp))
            Text("Workout complete", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLargeEmphasized, textAlign = TextAlign.Center)
            Text(s.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(Icons.Rounded.Timer, FormColors.Carbs, "Time", Modifier.weight(1f)) { duration((s.elapsedMs * p()).toLong()) }
                    StatTile(Icons.Rounded.Layers, FormColors.Positive, if (sets == 1) "Set" else "Sets", Modifier.weight(1f)) { "${(sets * p()).roundToInt()}" }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(Icons.Rounded.FitnessCenter, FormColors.Fats, "Exercises", Modifier.weight(1f)) { "${(s.done * p()).roundToInt()}/${s.total}" }
                    // Body-weight or timed sessions have no volume: reps instead, or nothing.
                    when {
                        volume > 0 -> StatTile(Icons.Rounded.MonitorWeight, FormColors.Volume, "Volume", Modifier.weight(1f)) { "${compact(volume * p())} ${units.weight}" }
                        reps > 0 -> StatTile(Icons.Rounded.Repeat, FormColors.Volume, "Reps", Modifier.weight(1f)) { "${(reps * p()).roundToInt()}" }
                    }
                }
            }
            // Heart rate from Health Connect (Recovery on): it arrives once the watch has synced, so it may appear a moment later.
            val start = s.logs.firstNotNullOfOrNull { it.sessionId?.toLongOrNull() }
            val heart = start?.let { vm.data.health.workouts[com.thehhr.form.data.HealthLogic.workoutKey(it)] }
            androidx.compose.animation.AnimatedVisibility(heart != null,
                enter = androidx.compose.animation.fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + androidx.compose.animation.expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec())) {
                heart?.let { HeartCard(it, Modifier.padding(top = 12.dp)) }
            }
            // M3 sheets put the action at the bottom, full width, like Save in the meal editor; hide() slides the sheet away first.
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { scope.launch { state.hide() }.invokeOnCompletion { vm.finished = null } }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight),
            ) { Text("Done", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)) }
        }
    }
}

/** Average and peak heart rate, and minutes in each zone (50–60% up to 90%+ of max) as one segmented bar. */
@Composable
fun HeartCard(h: com.thehhr.form.data.WorkoutHeart, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MonitorHeart, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${h.avg} bpm average", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text("Peak ${h.peak} bpm", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (h.zoneMin.any { it > 0 }) {
                Row(Modifier.fillMaxWidth().height(10.dp).clip(androidx.compose.foundation.shape.CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    h.zoneMin.forEachIndexed { i, m ->
                        if (m > 0) Box(Modifier.weight(m.toFloat()).fillMaxHeight().background(MaterialTheme.colorScheme.error.copy(alpha = 0.25f + 0.75f * i / 4)))
                    }
                }
                Text("Zones 1–5: " + h.zoneMin.joinToString(" · ") { "$it" } + " min", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "45 sec", "12 min", "1h 5m" (short, so it fits the tile). */
private fun duration(ms: Long): String {
    val m = ms / 60_000
    return when {
        m < 1 -> "${ms / 1000} sec"
        m < 60 -> "$m min"
        else -> "${m / 60}h ${m % 60}m"
    }
}

/** Icon on a tinted shape, the number, its label. [value] is read here so counting up redraws only this tile. */
@Composable
private fun StatTile(icon: ImageVector, tint: Color, label: String, modifier: Modifier, value: () -> String) {
    val text = value()
    Card(
        modifier.semantics(mergeDescendants = true) { contentDescription = "$label $text" }, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(24.dp), tint = tint)
            }
            Spacer(Modifier.height(12.dp))
            // Shrinks rather than clips when a long value ("12.4k kg", large system font) outgrows a narrow tile.
            val style = MaterialTheme.typography.headlineMediumEmphasized
            androidx.compose.foundation.text.BasicText(text, style = style.copy(color = MaterialTheme.colorScheme.onSurface, fontFeatureSettings = "tnum"),
                maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = style.fontSize))
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
