@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.animation.togetherWith

import androidx.compose.material3.CardDefaults

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.animation.animateContentSize
import com.thehhr.form.data.isSkipPlaceholder
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.PhotoCamera
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.DayLog
import com.thehhr.form.data.Fuel
import com.thehhr.form.data.Meal
import com.thehhr.form.data.MealEntry
import com.thehhr.form.data.jsNum
import com.thehhr.form.data.jsNumber
import com.thehhr.form.data.jsRound
import com.thehhr.form.HealthSync
import com.thehhr.form.data.WorkoutLogic
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import com.thehhr.form.data.HealthLogic
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun FuelTab(vm: FormStore, nav: Nav) {
    var date by rememberSaveable { mutableStateOf(vm.todayKey) }
    var logging by remember { mutableStateOf(false) }
    LaunchedEffect(vm.pendingDestination) { if (vm.pendingDestination == "Home:log") { vm.pendingDestination = null; date = vm.todayKey; logging = true } }
    // Changing day keeps the page in place (like Progress): numbers roll and the meal rows animate in and out.
    FuelDay(vm, nav, date, { date = it }) { logging = true }
    if (logging) LogMealSheet(vm, date, vm.data.history[date] ?: DayLog()) { logging = false }
}

@Composable
private fun FuelDay(vm: FormStore, nav: Nav, date: String, onDate: (String) -> Unit, onLog: () -> Unit) {
    val day = vm.data.history[date] ?: DayLog()
    val isToday = date == vm.todayKey
    val ld = LocalDate.parse(date)
    val targets = Fuel.effective(vm.data.profile, vm.data.prefs.units)
    val cals = day.meals.sumOf { it.cals }
    val p = day.meals.sumOf { it.p }; val c = day.meals.sumOf { it.c }; val f = day.meals.sumOf { it.f }
    // No spacedBy: grouped meal rows bring their own 2 dp gap; other items pad themselves.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp + LocalNavInset.current)) {
        item {
            PeriodNav(if (isToday) "Today" else displayDate(date), "day", { onDate(ld.minusDays(1).toString()) },
                { onDate(ld.plusDays(1).toString()) }, !isToday, onLabel = { onDate(vm.todayKey) })
        }
        // Home's first card: the day's training (start today's routine here), then burn and steps when Health Connect is on.
        item { ActivityCard(vm, nav, date) }
        item { HealthCard(vm, nav, date) }
        item {
            // Hero: calories left, with the ring; macros and water as matching tonal tiles below.
            val left = targets.cals - cals
            // Over the target the card turns to the error colours, so "over" reads differently from "left".
            val over = left < 0
            val fx = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
            val container by androidx.compose.animation.animateColorAsState(
                if (over) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer, fx, label = "calsBg")
            val accent by androidx.compose.animation.animateColorAsState(
                if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fx, label = "calsAccent")
            val ink by androidx.compose.animation.animateColorAsState(
                if (over) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer, fx, label = "calsInk")
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = container, contentColor = ink)) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Calories", style = MaterialTheme.typography.labelLargeEmphasized, color = accent)
                        RollingText("${jsRound(kotlin.math.abs(left))}", if (over) -left else left, style = MaterialTheme.typography.displaySmallEmphasized)
                        Text(if (!over) "kcal left of ${jsRound(targets.cals)}" else "kcal over ${jsRound(targets.cals)}",
                            style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.8f))
                    }
                    Box(contentAlignment = Alignment.Center) {
                        CircularWavyProgressIndicator(progress = eased((cals / targets.cals).toFloat()).let { v -> { v } }, modifier = Modifier.size(96.dp), color = accent)
                        RollingText("${jsRound(cals / targets.cals * 100)}%", cals, style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Macro("Protein", p, targets.p, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                Macro("Carbs", c, targets.c, FormColors.Carbs, Modifier.weight(1f))
                Macro("Fat", f, targets.f, FormColors.Fats, Modifier.weight(1f))
            }
        }
        item {
            Card(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center) { Icon(Icons.Rounded.LocalDrink, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Water", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                            Row(verticalAlignment = Alignment.Bottom) {
                                RollingText("${jsRound(day.water)}", day.water, style = MaterialTheme.typography.titleMediumEmphasized)
                                Text(" / ${jsRound(targets.water)} ml", style = MaterialTheme.typography.titleMediumEmphasized)
                            }
                        }
                        androidx.compose.material3.FilledTonalIconButton(onClick = { vm.addWater(date, -250.0) }, enabled = day.water > 0,
                            shapes = androidx.compose.material3.IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Remove, "Remove 250 ml") }
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.FilledIconButton(onClick = { vm.addWater(date, 250.0) },
                            shapes = androidx.compose.material3.IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Add 250 ml") }
                    }
                    LinearWavyProgressIndicator(progress = eased((day.water / targets.water).toFloat()).let { v -> { v } }, Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Button(
                onClick = onLog, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
            ) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("Log meal", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)) }
        }
        val cats = Fuel.SLOTS + day.meals.map { it.category }.distinct().filter { it !in Fuel.SLOTS }
        cats.forEach { cat ->
            val meals = day.meals.filter { it.category == cat }
            if (meals.isNotEmpty()) {
                item(key = "h-$cat") { SectionTitle("$cat · ${jsRound(meals.sumOf { it.cals })} kcal", Modifier.animateItem()) }
                itemsIndexed(meals, key = { _, m -> "m-${m.id}-${m.name}" }) { i, m ->
                    val skipped = m.isSkipPlaceholder
                    GroupedItem(
                        i, meals.size, modifier = Modifier.animateItem(),
                        supporting = if (skipped) null else ({ Text("${jsNum(m.p)}p · ${jsNum(m.c)}c · ${jsNum(m.f)}f") }),
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!skipped) Text("${jsRound(m.cals)}", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary)
                                IconButton(onClick = { vm.deleteMealEntry(date, m.id) }) { Icon(Icons.Rounded.Close, "Remove ${m.name}") }
                            }
                        },
                    ) { Text(m.name, color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified) }
                }
            }
        }
        if (day.meals.isEmpty()) item(key = "empty") { EmptyNote("Nothing logged yet", Modifier.animateItem()) }
    }
}

@Composable
private fun Macro(label: String, value: Double, target: Double, color: Color, modifier: Modifier) {
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = color)
            RollingText("${jsRound(value)}", value, style = MaterialTheme.typography.titleLargeEmphasized)
            Text("of ${jsRound(target)} g", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinearWavyProgressIndicator(progress = eased((value / target.coerceAtLeast(1.0)).toFloat()).let { v -> { v } }, Modifier.fillMaxWidth(), color = color)
        }
    }
}

@Composable
private fun LogMealSheet(vm: FormStore, date: String, day: DayLog, onClose: () -> Unit) {
    var slot by remember { mutableStateOf(Fuel.SLOTS.firstOrNull { s -> day.meals.none { it.category == s } } ?: "Snacks") }
    var mode by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Meal?>(null) }
    var grams by remember { mutableStateOf(100.0) }
    var name by remember { mutableStateOf("") }
    var mp by remember { mutableStateOf(0.0) }; var mc by remember { mutableStateOf(0.0) }; var mf by remember { mutableStateOf(0.0) }
    val addLabel = "Add to $slot"
    FormSheet(onDismissRequest = onClose) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Log meal", Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized)
                Text("Hold a meal to skip it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val view = androidx.compose.ui.platform.LocalView.current
            // Web parity: holding Breakfast / Lunch / Dinner logs a zero "Skipped" entry for that slot.
            ChoiceGroup(Fuel.SLOTS.map { it to it }, slot, { slot = it }, longPressLabel = "Skip this meal", onLongPress = { s ->
                if (s == "Snacks") return@ChoiceGroup
                // A slot that already has food can't be skipped: the hold does nothing and the sheet stays open.
                if (vm.data.history[date]?.meals.orEmpty().any { it.category == s && !it.isSkipPlaceholder }) return@ChoiceGroup
                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                close { vm.skipMeal(date, s) }
            })
            // Library, a picked meal, or manual entry: fade between them while the sheet's height springs to fit.
            // The state carries the picked Meal, so the outgoing view keeps drawing it while it fades.
            val view3: Any = if (mode == 1) "manual" else picked ?: "library"
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            val size = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
            androidx.compose.animation.AnimatedContent(view3, transitionSpec = {
                (androidx.compose.animation.fadeIn(fade) togetherWith androidx.compose.animation.fadeOut(fade))
                    .using(androidx.compose.animation.SizeTransform { _, _ -> size })
            }, label = "logMeal") { v ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (v != "manual") {
                val meal = v as? Meal
                if (meal == null) {
                    androidx.compose.material3.TextField(
                        query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(androidx.compose.material.icons.Icons.Rounded.Search, null) },
                        placeholder = { Text("Search meals") }, shape = MaterialTheme.shapes.extraLarge,
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                    )
                    val list = vm.data.meals.filter { it.name.contains(query.trim(), true) }
                        .sortedWith(compareByDescending<Meal> { it.liked }.thenBy { it.name.lowercase() })
                    if (list.isEmpty()) EmptyNote("No meals yet. Tap Add to log one by hand, or save some in Plans → Meals.")
                    // Library first; a FAB opens manual entry (name + macros) for anything not in the library.
                    Box(Modifier.fillMaxWidth()) {
                    LazyColumn(Modifier.heightIn(max = 360.dp), contentPadding = PaddingValues(bottom = 72.dp)) {
                        itemsIndexed(list, key = { _, m -> m.id }) { i, m ->
                            GroupedItem(i, list.size, modifier = Modifier.animateItem(), onClick = { picked = m; grams = m.defaultGrams },
                                // kcal of the serving shown beside it (the per-100 g figure read as the serving's).
                                supporting = { Text("${jsNum(m.defaultGrams)} g serving") },
                                trailing = { Text("${jsRound(Fuel.entryFor(m, m.defaultGrams, "", "").cals)} kcal", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary) },
                            ) { Text(m.name) }
                        }
                    }
                    androidx.compose.material3.ExtendedFloatingActionButton(onClick = { mode = 1 }, icon = { Icon(Icons.Rounded.Add, null) },
                        text = { Text("Add") }, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
                    }
                } else {
                    val e = Fuel.entryFor(meal, grams, slot, "")
                    androidx.compose.material3.Card(shape = MaterialTheme.shapes.extraLarge,
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(meal.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2)
                            Text("${jsRound(e.cals)} kcal", style = MaterialTheme.typography.headlineMediumEmphasized, color = MaterialTheme.colorScheme.primary)
                            Text("${jsNum(e.p)} g protein · ${jsNum(e.c)} g carbs · ${jsNum(e.f)} g fat", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("Grams", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
                    StepperField(grams, "grams", 10.0, 1.0..5000.0, { grams = it }, Modifier.fillMaxWidth())
                    Button(onClick = { close { vm.logMeal(date, Fuel.entryFor(meal, grams, slot, vm.newMealEntryId())) } },
                        shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                        Text(addLabel, style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                    }
                    TextButton(onClick = { picked = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Choose another meal") }
                }
            } else {
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                MacroSteppers(mp, mc, mf, { mp = it }, { mc = it }, { mf = it })
                val kcal = Fuel.kcal(mp, mc, mf)
                Text("${jsNum(kcal)} kcal", style = MaterialTheme.typography.headlineSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                Button(enabled = name.isNotBlank(), onClick = {
                    close { vm.logMeal(date, MealEntry(vm.newMealEntryId(), name.trim(), kcal, mp, mc, mf, slot)) }
                }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                    Text(addLabel, style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
                }
                TextButton(onClick = { mode = 0 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back to library") }
            }
            }
            }
        }
    }
}

/**
 * The day's burn: Health Connect active calories (phone, watch, Samsung Health…) plus an estimate for each Form
 * workout that day, with steps. A watch's burn inside a workout replaces the estimate when higher, never adds to it.
 */
@Composable
private fun ActivityCard(vm: FormStore, nav: Nav, date: String) {
    val health = vm.device.healthEnabled
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kg = Fuel.weightKg(vm.data.profile, vm.data.prefs.units)
    val sessions = remember(vm.data.logs, vm.data.routines, date, kg) { WorkoutLogic.daySessions(vm.data, date, kg) }
    val windows = sessions.mapNotNull { s -> s.start?.let { it to s.end!! } }
    // Not keyed by date: the card stays put while the next day loads, and its numbers roll like the rest of the page.
    var hc by remember { mutableStateOf<HealthSync.Activity?>(null) }
    // Re-read on every return to the app: steps keep counting while Form is in the background.
    androidx.lifecycle.compose.LifecycleResumeEffect(date, windows) {
        val job = scope.launch { if (health) hc = HealthSync.activity(ctx, LocalDate.parse(date), windows) ?: HealthSync.Activity(null, null) }
        onPauseOrDispose { job.cancel() }
    }
    val during = hc?.during.orEmpty()
    val (total, burns) = HealthSync.burned(sessions, hc)
    val steps = hc?.steps
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        // One 20 dp inset for everything in the card: the steps, the day row's button and the session burns end on one edge.
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Activity", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingText("${jsRound(total)}", total, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(" kcal burned", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
                if (health) Column(horizontalAlignment = Alignment.End) {
                    RollingText(steps?.let { "%,d".format(it) } ?: "—", (steps ?: 0L).toDouble(), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text("steps", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // What's left to do today: a paused workout to resume, today's routine to start (until it's been done), or rest.
            val w = vm.workout
            val today = date == vm.todayKey
            val planned = if (today) vm.todaysRoutine() else null
            when {
                today && w != null -> DayRow(Icons.Rounded.PlayArrow, w.routineName, if (w.paused) "Paused" else "In progress") {
                    Button(onClick = { if (w.paused) vm.togglePause() }, shapes = ButtonDefaults.shapes()) { Text("Resume") }
                }
                planned != null && sessions.none { it.name == planned.name } -> DayRow(Icons.Rounded.FitnessCenter, planned.name, routineLine(vm, planned)) {
                    Button(onClick = { startRoutine(vm, planned) }, enabled = planned.items.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Start") }
                }
                sessions.isEmpty() -> DayRow(Icons.Rounded.Bedtime, "Rest day", if (today) "Nothing scheduled" else "No workout logged") {
                    if (today) FilledTonalButton(onClick = { nav.selectTab(Tab.Plans) }, shapes = ButtonDefaults.shapes()) { Text("Routines") }
                }
            }
            sessions.forEachIndexed { i, s ->
                val estimate = (s.start?.let { during[it] } ?: 0.0) < s.kcal
                Row(Modifier.height(48.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie6Sided.toShape()).background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.FitnessCenter, null, tint = MaterialTheme.colorScheme.onTertiaryContainer) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("${minutes(s.minutes)} · ${s.sets} ${if (s.sets == 1) "set" else "sets"}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // "~" marks Form's estimate; a watch's measured burn shows bare.
                    Text("${if (estimate) "~" else ""}${jsRound(burns[i])} kcal", style = MaterialTheme.typography.titleSmallEmphasized)
                }
            }
        }
    }
}

/**
 * Home's health for the day: last night's sleep, the mood check-in, doses to take and habits to tick off. Tap the card
 * for the Health screen (history, charts and setup).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HealthCard(vm: FormStore, nav: Nav, date: String) {
    val r = vm.data.health.recovery[date]
    val checkIn = vm.data.health.checkins[date]
    var checking by remember { mutableStateOf(false) }
    Card(onClick = { nav.push(Route.Health) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                Spacer(Modifier.width(12.dp))
                Text("Health", Modifier.weight(1f), style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open Health", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                r != null && (r.sleepMin != null || r.restingHr != null) -> DayRow(Icons.Rounded.Bedtime,
                    r.sleepMin?.let { "${HealthTrends.duration(it)} sleep" } ?: "Resting heart rate",
                    listOfNotNull(r.bedtime?.let { b -> r.wake?.let { w -> "$b – $w" } }, r.restingHr?.let { "resting HR $it bpm" }).joinToString(" · ")) {}
                !vm.device.recoveryEnabled -> DayRow(Icons.Rounded.Bedtime, "Sleep & heart rate", "Connect Health Connect in Settings") {}
                else -> DayRow(Icons.Rounded.Bedtime, "No sleep data", if (date == vm.todayKey) "Nothing synced for last night yet" else "Nothing synced for this night") {}
            }
            if (checkIn != null) DayRow(Icons.Rounded.Mood, "Feeling ${HealthLogic.MOODS[checkIn.mood - 1].lowercase()}",
                "Energy ${HealthLogic.ENERGY[checkIn.energy - 1].lowercase()}" + if (checkIn.note.isNotEmpty()) " · ${checkIn.note}" else "") {
                TextButton(onClick = { checking = true }) { Text("Edit") }
            } else DayRow(Icons.Rounded.Mood, if (date == vm.todayKey) "How are you today?" else "No check-in", "Mood and energy") {
                FilledTonalButton(onClick = { checking = true }, shapes = ButtonDefaults.shapes()) { Text("Check in") }
            }
            HealthToday(vm, date)
        }
    }
    if (checking) CheckInSheet(vm, date) { checking = false }
}

/** The day's doses (take, or undo) and habit chips, under the check-in on Home's Health card. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HealthToday(vm: FormStore, date: String) {
    val h = vm.data.health
    // Cycle (opt-in): today's day and phase, from the last logged start.
    if (vm.device.cycleEnabled && date == vm.todayKey) HealthLogic.cycle(h.periodStarts, LocalDate.parse(date))?.let { c ->
        DayRow(Icons.Rounded.CalendarMonth, "Cycle day ${c.day}", "${c.phase} · next ~${displayDate(c.nextStart.toString())}") {}
    }
    HealthLogic.dosesOn(h.medications, h.doses, date).forEach { d ->
        val log = d.log
        DayRow(Icons.Rounded.Medication, "${d.med.name} · ${d.time}",
            listOfNotNull(d.med.dose.takeIf { it.isNotBlank() }, if (log == null) null else if (log.taken) "taken" else "skipped").joinToString(" · ").ifEmpty { "Due" }) {
            if (log == null) FilledTonalButton(onClick = { vm.logDose(date, d.med.id, d.time, true) }, shapes = ButtonDefaults.shapes()) { Text("Take") }
            else TextButton(onClick = { vm.logDose(date, d.med.id, d.time, null) }) { Text("Undo") }
        }
    }
    if (h.habits.isNotEmpty()) {
        val done = h.habitDays[date].orEmpty()
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            h.habits.forEach { x ->
                val on = x.id in done
                androidx.compose.material3.FilterChip(selected = on, onClick = { vm.toggleHabit(date, x.id) }, label = { Text(x.name) },
                    leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null)
            }
        }
    }
}

/** One row of the day card: a tonal shape with an icon, two lines, and an action. */
@Composable
private fun DayRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, action: @Composable () -> Unit) {
    // Fixed height: a button's 48dp touch target would otherwise make rows with one taller, and the card jump between days.
    Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie6Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        action()
    }
}

private fun minutes(m: Int) = if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
