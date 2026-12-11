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
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import com.thehhr.form.data.HealthLogic
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
        // Home's first card: the day's training (start today's routine here), burn and steps, and the day's health at a glance.
        // Tapping it opens the Health page on this day.
        item { ActivityCard(vm, nav, date) }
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
                // Same 20 dp inset as the Activity and Calories cards above, so their content lines up.
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { vm.deleteMealEntry(date, m.id) }) { Icon(Icons.Rounded.Close, "Remove ${m.name}") }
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
                    TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { picked = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Choose another meal") }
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
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { mode = 0 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back to library") }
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
    val (counted, burns) = HealthSync.burned(sessions, hc)
    // A burn entered by hand on the Health page is the day's whole burn.
    val total = vm.data.health.manual[date]?.kcalBurned?.toDouble() ?: counted
    // Steps entered by hand on the Health page win over Health Connect's count for that day.
    val steps = vm.data.health.manual[date]?.steps?.toLong() ?: hc?.steps
    // Home's one card: the whole card opens the Health page on this day (the buttons inside keep their own action).
    Card(onClick = { nav.push(Route.Health(date)) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        // One 20 dp inset for everything in the card: the steps, the day row's button and the session burns end on one edge.
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val goal = HealthLogic.stepGoal(vm.data.health)
            val tracking = health || steps != null
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                // Steps toward the daily goal as a wavy ring around the walking badge (on the left, where the eye starts).
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    if (tracking) CircularWavyProgressIndicator(progress = eased((steps ?: 0L).toFloat() / goal).let { v -> { v } }, modifier = Modifier.matchParentSize())
                    Box(Modifier.size(if (tracking) 32.dp else 44.dp).clip(androidx.compose.material3.MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, null, Modifier.size(if (tracking) 18.dp else 24.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Activity", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingText("${jsRound(total)}", total, style = MaterialTheme.typography.titleMediumEmphasized)
                        Text(" kcal burned", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
                if (tracking) Column(horizontalAlignment = Alignment.End) {
                    RollingText(steps?.let { "%,d".format(it) } ?: "—", (steps ?: 0L).toDouble(), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text("of ${"%,d".format(goal)} steps", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // What's left to do today: a paused workout to resume, today's routine to start (until it's been done), or rest.
            val w = vm.workout
            val today = date == vm.todayKey
            val planned = if (today) vm.todaysRoutine() else null
            // Which row shows; starting, pausing or finishing a workout crossfades between them instead of snapping.
            val state = when {
                today && w != null -> if (w.paused) "paused" else "running"
                planned != null && sessions.none { it.name == planned.name } -> "plan:${planned.id}"
                sessions.isEmpty() -> "rest"
                else -> "none"
            }
            val fx = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            val size = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
            androidx.compose.animation.AnimatedContent(state, transitionSpec = {
                (androidx.compose.animation.fadeIn(fx) togetherWith androidx.compose.animation.fadeOut(fx)).using(androidx.compose.animation.SizeTransform(clip = false) { _, _ -> size })
            }, label = "dayRow") { st ->
                when {
                    st == "paused" || st == "running" -> vm.workout?.let { cur ->
                        DayRow(Icons.Rounded.PlayArrow, cur.routineName, if (cur.paused) "Paused" else "In progress · clock running") {
                            Button(onClick = { if (cur.paused) vm.togglePause(); vm.workoutHidden = false }, shapes = ButtonDefaults.shapes()) { Text(if (cur.paused) "Resume" else "Open") }
                        }
                    }
                    st.startsWith("plan:") -> vm.data.routines.firstOrNull { "plan:${it.id}" == st }?.let { r ->
                        DayRow(Icons.Rounded.FitnessCenter, r.name, routineLine(vm, r)) {
                            Button(onClick = { startRoutine(vm, r) }, enabled = r.items.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Start") }
                        }
                    }
                    st == "rest" -> DayRow(Icons.Rounded.SelfImprovement, "Rest day", if (today) "Nothing scheduled" else "No workout logged") {
                        if (today) FilledTonalButton(onClick = { nav.selectTab(Tab.Plans) }, shapes = ButtonDefaults.shapes()) { Text("Routines") }
                    }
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
                        // Average heart rate when Health Connect has it (Recovery on).
                        val heart = s.start?.let { vm.data.health.workouts[HealthLogic.workoutKey(it)] }
                        Text("${minutes(s.minutes)} · ${s.sets} ${if (s.sets == 1) "set" else "sets"}" + (heart?.let { " · ${it.avg} bpm avg" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    // "~" marks Form's estimate; a watch's measured burn shows bare.
                    Text("${if (estimate) "~" else ""}${jsRound(burns[i])} kcal", style = MaterialTheme.typography.titleSmallEmphasized)
                }
            }
            HealthGlance(vm, nav, date)
        }
    }
}

/**
 * The bottom row of Home's Activity card: the day's health at a glance (last night's sleep, doses left, habits done,
 * mood), with a chevron to the Health page where each is taken, ticked or entered.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HealthGlance(vm: FormStore, nav: Nav, date: String) {
    val h = vm.data.health
    val night = HealthLogic.night(h, date)
    val doses = HealthLogic.dosesOn(h.medications, h.doses, date)
    val asNeeded = h.medications.any { it.asNeeded }
    val habitsDone = h.habitDays[date].orEmpty().count { id -> h.habits.any { it.id == id } }
    val mood = h.checkins[date]
    val today = date == vm.todayKey
    // Each pill acts in place (a small sheet), so taking a dose or ticking a habit doesn't need the Health page.
    var sheet by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // One line that scrolls sideways (never wraps), so the card keeps its height from day to day.
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            var any = false
            if (today) HealthLogic.readiness(h, vm.data.logs, LocalDate.parse(date))?.let { r ->
                any = true; Glance(Icons.Rounded.Bolt, r.label, "Readiness") { nav.push(Route.Health(date)) }
            }
            if (night != null) { any = true; Glance(Icons.Rounded.Bedtime, HealthTrends.duration(night.minutes), "Slept", progress = night.minutes.toFloat() / HealthLogic.sleepGoal(h)) { sheet = "sleep" } }
            else if (today) { any = true; Glance(Icons.Rounded.Bedtime, "Log sleep", null) { sheet = "sleep" } }
            if (doses.isNotEmpty() || asNeeded) {
                any = true
                val open = doses.count { it.log == null }
                Glance(Icons.Rounded.Medication, when { doses.isEmpty() -> "Medication"; open == 0 -> "All taken"; else -> "$open due" }, "Medication") { sheet = "meds" }
            }
            if (h.habits.isNotEmpty()) { any = true; Glance(Icons.Rounded.CheckCircle, "$habitsDone/${h.habits.size}", "Habits done") { sheet = "habits" } }
            if (mood != null) { any = true; Glance(Icons.Rounded.Mood, HealthLogic.MOODS[mood.mood - 1], "Mood") { sheet = "mood" } }
            else if (today) { any = true; Glance(Icons.Rounded.Mood, "Check in", null) { sheet = "mood" } }
            if (!any) Glance(Icons.Rounded.Favorite, "Health", null) { nav.push(Route.Health(date)) }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    when (sheet) {
        "sleep" -> SleepSheet(vm, date) { sheet = null }
        "meds" -> DosesSheet(vm, date) { sheet = null }
        "habits" -> HabitsSheet(vm, date) { sheet = null }
        "mood" -> CheckInSheet(vm, date) { sheet = null }
    }
}

/** A small tonal stat pill: icon (or a goal ring) and short text that rolls when it changes; tapping runs [onClick]. */
@Composable
private fun Glance(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, label: String?, progress: Float? = null, onClick: () -> Unit) {
    androidx.compose.material3.Surface(onClick = onClick, shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.semantics(mergeDescendants = true) { if (label != null) contentDescription = "$label $text" }) {
        Row(Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // With a goal, a tiny ring stands in for the icon and fills toward it.
            if (progress != null) {
                val p = eased(progress)
                androidx.compose.material3.CircularProgressIndicator(progress = { p }, modifier = Modifier.size(16.dp),
                    strokeWidth = 2.5.dp, trackColor = MaterialTheme.colorScheme.outlineVariant)
            } else Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            RollingText(text, 0.0, style = MaterialTheme.typography.labelLarge)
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
