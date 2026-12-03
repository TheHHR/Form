@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.thehhr.form.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.jsTitle

/**
 * A number setting as a grouped row with a slider: drag for big moves, − / + for one step. The value only saves
 * when the drag ends (one vault write, not one per pixel). A stored value outside [range] widens the track.
 */
@Composable
fun SliderItem(
    index: Int,
    count: Int,
    title: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    format: (Double) -> String,
    footer: (@Composable () -> Unit)? = null,
    /** Slider only, no − / + (onboarding, where the page must fit one screen). */
    compact: Boolean = false,
    onSet: (Double) -> Unit,
) {
    val lo = minOf(range.start, value)
    val hi = maxOf(range.endInclusive, value)
    fun snap(x: Double) = (Math.round(x / step) * step).let { Math.round(it * 100) / 100.0 }.coerceIn(lo, hi)
    var v by remember(value) { mutableDoubleStateOf(value) }
    if (compact) {
        // One line: title · slider · value, so a page of these fits a phone screen.
        GroupedItem(index, count, supporting = footer) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.width(96.dp), maxLines = 2) // fixed, so the sliders line up row to row
                Slider(
                    value = v.toFloat(), onValueChange = { v = snap(it.toDouble()) },
                    onValueChangeFinished = { if (v != value) onSet(v) },
                    valueRange = lo.toFloat()..hi.toFloat(),
                    modifier = Modifier.weight(1f).semantics { contentDescription = title },
                )
                Text(format(v), Modifier.widthIn(min = 56.dp), style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
        return
    }
    GroupedItem(
        index, count,
        supporting = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) IconButton(onClick = { onSet(snap(v - step)) }, enabled = v > lo, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Remove, "Decrease $title")
                    }
                    Slider(
                        value = v.toFloat(), onValueChange = { v = snap(it.toDouble()) },
                        onValueChangeFinished = { if (v != value) onSet(v) },
                        valueRange = lo.toFloat()..hi.toFloat(),
                        modifier = Modifier.weight(1f).semantics { contentDescription = title },
                    )
                    if (!compact) IconButton(onClick = { onSet(snap(v + step)) }, enabled = v < hi, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Add, "Increase $title")
                    }
                }
                footer?.invoke()
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            Text(format(v), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * A choice from a short ordered list as a stepped slider (one stop per option), in the compact one-line layout,
 * with the picked option explained underneath. A stored value that isn't one of the options snaps to the nearest.
 */
@Composable
fun StopSliderItem(index: Int, count: Int, title: String, options: List<Pair<Double, Pair<String, String>>>, value: Double, onPick: (Double) -> Unit) {
    val sorted = options.sortedBy { it.first }
    val at = sorted.indices.minBy { kotlin.math.abs(sorted[it].first - value) }
    fun label(i: Int) = sorted[i.coerceIn(sorted.indices)].second
    var i by remember(value) { androidx.compose.runtime.mutableIntStateOf(at) }
    GroupedItem(index, count, supporting = {
        val l = label(i)
        Text(listOf(l.first.substringAfter(" · ", ""), l.second).filter(String::isNotEmpty).joinToString(" · "))
    }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.width(80.dp), maxLines = 2)
            Slider(
                value = i.toFloat(), onValueChange = { i = Math.round(it).coerceIn(sorted.indices) },
                onValueChangeFinished = { if (sorted[i].first != value) onPick(sorted[i].first) },
                valueRange = 0f..sorted.lastIndex.toFloat(), steps = (sorted.size - 2).coerceAtLeast(0),
                modifier = Modifier.weight(1f).semantics { contentDescription = title },
            )
            Text(label(i).first.substringBefore(" · "), Modifier.widthIn(min = 72.dp), style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 2)
        }
    }
}

/** Formats a height stored the vault's way: centimetres, or inches when the units are ft / in. */
fun heightText(value: Double, ftIn: Boolean): String =
    if (ftIn) { val n = Math.round(value).toInt(); "${n / 12}′ ${n % 12}″" } else "${num(value)} cm"

/** Single-choice list (title + description per option) as a grouped list; the picked row is marked. */
@Composable
fun OptionList(options: List<Pair<Double, Pair<String, String>>>, value: Double, onPick: (Double) -> Unit) {
    Column {
        options.forEachIndexed { i, (v, labels) ->
            val selected = v == value
            SegmentedListItem(
                selected = selected, onClick = { onPick(v) },
                shapes = ListItemDefaults.segmentedShapes(i, options.size),
                modifier = Modifier.padding(bottom = if (i < options.lastIndex) ListItemDefaults.SegmentedGap else 0.dp),
                supportingContent = { Text(labels.second) },
                trailingContent = { if (selected) Icon(Icons.Rounded.Check, "Selected") },
                // Same surface as GroupedItem rows on a page; a sheet already supplies its own.
                colors = if (LocalInSheet.current) ListItemDefaults.segmentedColors()
                    else ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) { Text(labels.first) }
        }
    }
}

// The original app's choices (www/index.html).
val ACTIVITY = listOf(
    1.2 to ("Sedentary" to "Desk job, no workouts, <5,000 steps/day"),
    1.375 to ("Light" to "Desk job + gym 1–3 days/wk or ~7,000 steps"),
    1.55 to ("Moderate" to "Desk job + gym 3–5 days/wk or ~10,000 steps"),
    1.725 to ("Heavy" to "Active job + gym 5–6 days/wk or ~13,000 steps"),
    1.9 to ("Athlete / Extreme" to "Physical job + hard daily training"),
)
val STRATEGY = listOf(
    -500.0 to ("Cut" to "−500 kcal · ~0.5 kg loss/wk"),
    -250.0 to ("Mild cut" to "−250 kcal · ~0.25 kg loss/wk"),
    0.0 to ("Maintain" to "0 kcal · weight maintenance"),
    250.0 to ("Lean bulk" to "+250 kcal · clean muscle gain"),
    500.0 to ("Aggressive bulk" to "+500 kcal · maximum growth"),
)
val PROTEIN = listOf(
    2.0 to ("2.0 g/kg · Muscle growth" to "Optimal hypertrophy"),
    2.2 to ("2.2 g/kg · Fat loss / cut" to "Preserves muscle in a deficit"),
    1.8 to ("1.8 g/kg · Maintenance" to "Balanced fitness"),
    1.6 to ("1.6 g/kg · Baseline / endurance" to "General health"),
)

/** Body sliders shared by Settings and the setup screens: age, height, current and goal weight. */
@Composable
fun BodySliders(vm: FormStore, compact: Boolean = false) {
    val profile = vm.data.profile
    val units = vm.data.prefs.units
    val ftIn = units.height == "ftin"
    val lb = units.weight == "lb"
    val w = units.weight
    val wRange = if (lb) 80.0..440.0 else 35.0..200.0
    val wStep = if (lb) 1.0 else 0.5
    Column {
        SliderItem(0, 4, "Age", profile.age, 13.0..90.0, 1.0, { "${num(it)} yr" }, compact = compact) { vm.setProfile(vm.data.profile.copy(age = it)) }
        SliderItem(1, 4, "Height", profile.heightCm, if (ftIn) 48.0..87.0 else 120.0..220.0, 1.0, { heightText(it, ftIn) }, compact = compact) {
            vm.setProfile(vm.data.profile.copy(heightCm = it))
        }
        SliderItem(2, 4, "Current weight", profile.currentWeight, wRange, wStep, { "${num(it)} $w" }, compact = compact) { vm.setProfile(vm.data.profile.copy(currentWeight = it)) }
        SliderItem(3, 4, "Goal weight", profile.goalWeight, wRange, wStep, { "${num(it)} $w" }, compact = compact) { vm.setProfile(vm.data.profile.copy(goalWeight = it)) }
    }
}

/** Rest-time sliders (prefs clamp them to 30–300 s). */
@Composable
fun RestSliders(vm: FormStore, first: Int, count: Int, compact: Boolean = false) {
    val prefs = vm.data.prefs
    fun mmss(s: Double) = Math.round(s).toInt().let { if (it < 60) "$it s" else "%d:%02d".format(it / 60, it % 60) }
    SliderItem(first, count, if (compact) "Between sets" else "Rest between sets", prefs.restBetweenSets, 30.0..300.0, 5.0, ::mmss, compact = compact) { vm.setPrefs(vm.data.prefs.copy(restBetweenSets = it)) }
    SliderItem(first + 1, count, if (compact) "Between exercises" else "Rest between exercises", prefs.restBetweenExercises, 30.0..300.0, 5.0, ::mmss, compact = compact) { vm.setPrefs(vm.data.prefs.copy(restBetweenExercises = it)) }
}

/** Quick equipment presets, by what people tend to have. */
private val HOME = setOf("body weight", "dumbbell", "band", "resistance band", "kettlebell", "stability ball")

/**
 * Equipment the user has: presets, then one pill per equipment type. Unticked types are hidden from the library and
 * AI routines (stored as `hidden-equipment`). At least one type always stays on.
 */
@Composable
fun EquipmentPicker(vm: FormStore, showTypes: Boolean = true) {
    val all = vm.catalog.equipmentOptions
    val hidden = vm.data.prefs.hiddenEquipment.toSet()
    fun keep(have: Set<String>) {
        if (have.isEmpty()) return
        vm.setPrefs(vm.data.prefs.copy(hiddenEquipment = all.filter { it !in have }))
    }
    val have = all.filter { it !in hidden }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceGroup(
            listOf("gym" to "Full gym", "home" to "Home", "bw" to "Body weight"),
            when (have) { all.toSet() -> "gym"; all.filter { it in HOME }.toSet() -> "home"; setOf("body weight") -> "bw"; else -> "" },
            { when (it) { "gym" -> keep(all.toSet()); "home" -> keep(all.filter { e -> e in HOME }.toSet()); else -> keep(setOf("body weight")) } },
        )
        if (showTypes) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { e ->
                val on = e !in hidden
                Pill(on, { keep(if (on) have - e else have + e) }, { Text(jsTitle(e)) })
            }
        }
    }
}

/** One-line summary of [EquipmentPicker]'s choice for a Settings row. */
fun equipmentSummary(all: List<String>, hidden: List<String>): String {
    val have = all.filter { it !in hidden }
    return when {
        hidden.isEmpty() -> "All equipment"
        have.size <= 3 -> have.joinToString(", ") { jsTitle(it) }
        else -> "${have.size} of ${all.size} types"
    }
}

/** Accent swatches: the pick grows and morphs to a cookie with the expressive spring; dimmed while wallpaper colours win. */
@Composable
fun AccentPicker(vm: FormStore) {
    val prefs = vm.data.prefs
    Row(Modifier.fillMaxWidth().alpha(if (vm.dynamicColor) 0.4f else 1f), horizontalArrangement = Arrangement.SpaceBetween) {
        Accents.forEach { (name, colors) ->
            val selected = prefs.accent == name
            val scale by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0.82f,
                MaterialTheme.motionScheme.fastSpatialSpec(), label = "accent")
            Box(
                // Shrinks to fit: eight 44 dp swatches overflow a phone-width row.
                Modifier.weight(1f, fill = false).widthIn(max = 44.dp).aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip((if (selected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle).toShape())
                    .background(colors.first)
                    .clickable(enabled = !vm.dynamicColor) { vm.setPrefs(vm.data.prefs.copy(accent = name)) }
                    .semantics { role = Role.RadioButton; contentDescription = "Accent $name" + if (selected) ", selected" else "" },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(selected, enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut()) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = colors.second)
                }
            }
        }
    }
}
