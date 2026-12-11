@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.thehhr.form.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.BloodPressure
import com.thehhr.form.data.BodyDay
import com.thehhr.form.data.CheckIn
import com.thehhr.form.data.HealthLog
import com.thehhr.form.data.HealthLogic
import com.thehhr.form.data.Symptom
import com.thehhr.form.data.Medication
import com.thehhr.form.data.Habit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.jsNumber

/**
 * Health, opened from Home's Health card: sleep and resting heart rate from Health Connect, mood and energy, body
 * measurements, blood pressure and symptoms. Each section shows its trend or latest entries and logs from a sheet.
 */
@Composable
fun HealthScreen(vm: FormStore, nav: Nav) {
    val health = vm.data.health
    val units = vm.data.prefs.units
    val length = lengthUnit(vm)
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var checkingIn by remember { mutableStateOf(false) }
    var measuring by remember { mutableStateOf(false) }
    var loggingBp by remember { mutableStateOf(false) }
    var symptom by remember { mutableStateOf<Symptom?>(null) } // an empty id adds a new one
    var med by remember { mutableStateOf<Medication?>(null) } // likewise
    var habit by remember { mutableStateOf<Habit?>(null) }
    val today = java.time.LocalDate.now()
    var cycleOn by remember { mutableStateOf(vm.device.cycleEnabled) }
    var remind by remember { mutableStateOf(vm.device.medReminders) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pickingPeriod by remember { mutableStateOf(false) }
    val cycle = remember(health) { HealthLogic.cycle(health.periodStarts, today) }
    val sleep = remember(health) { HealthTrends.sleep(health) }
    val heart = remember(health) { HealthTrends.resting(health) }
    val mood = remember(health) { HealthTrends.mood(health) }
    val weight = remember(health, units) { HealthTrends.body(health, "Weight", units.weight) { it.weight } }
    val measures = remember(health, length) {
        listOf(
            HealthTrends.body(health, "Waist", length) { it.waist } to true,
            HealthTrends.body(health, "Chest", length) { it.chest } to false,
            HealthTrends.body(health, "Arms", length) { it.arms } to false,
            HealthTrends.body(health, "Body fat", "%") { it.bodyFat } to true,
        ).filter { it.first.points.isNotEmpty() }
    }
    val readings = remember(health) { health.bloodPressure.toSortedMap().entries.reversed().take(7) }
    val symptoms = remember(health) { health.symptoms.sortedWith(compareBy<Symptom> { it.resolved }.thenByDescending { it.date }).take(12) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { FormTopBar("Health", scroll, onBack = nav::pop) },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
            // Daily things first: they're ticked off on Home, set up here.
            item(key = "med-title") { SectionTitle("Medications") { TextButton(onClick = { med = Medication("", "") }) { Text("Add") } } }
            itemsIndexed(health.medications, key = { _, m -> "med-${m.id}" }) { i, m ->
                val taken = HealthLogic.adherence(m, health.doses, today)
                GroupedItem(i, health.medications.size, modifier = Modifier.animateItem(), onClick = { med = m },
                    supporting = { Text(listOfNotNull(m.dose.takeIf { it.isNotBlank() }, m.times.joinToString(", ").ifEmpty { "No times set" }).joinToString(" · ")) },
                    trailing = if (taken != null) ({ LevelChip("$taken% taken", if (taken >= 80) 0 else if (taken >= 50) 1 else 2) }) else null,
                ) { Text(m.name, style = MaterialTheme.typography.titleSmall) }
            }
            if (health.medications.isEmpty()) item(key = "med-empty") { EmptyNote("Add a medication or supplement to tick it off on Home each day.") }
            else {
                item(key = "med-note") {
                    Text("Taken: the share of doses ticked off over the last 7 days.", Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item(key = "med-remind") {
                    GroupedItem(0, 1, onClick = { remind = !remind; vm.device.medReminders = remind; com.thehhr.form.MedReminders.schedule(ctx, vm) },
                        supporting = { Text("A notification when a dose is due, with Taken") },
                        trailing = { androidx.compose.material3.Switch(remind, onCheckedChange = null) }) { Text("Reminders") }
                }
            }

            item(key = "habit-title") { SectionTitle("Habits") { TextButton(onClick = { habit = Habit("", "") }) { Text("Add") } } }
            itemsIndexed(health.habits, key = { _, x -> "habit-${x.id}" }) { i, x ->
                val streak = HealthLogic.streak(x.id, health.habitDays, today)
                val week = (0..6).count { x.id in health.habitDays[today.minusDays(it.toLong()).toString()].orEmpty() }
                GroupedItem(i, health.habits.size, modifier = Modifier.animateItem(), onClick = { habit = x },
                    supporting = { Text("$week of the last 7 days") },
                    trailing = if (streak > 1) ({ LevelChip("$streak-day streak", 0) }) else null,
                ) { Text(x.name, style = MaterialTheme.typography.titleSmall) }
            }
            if (health.habits.isEmpty()) item(key = "habit-empty") { EmptyNote("Add a habit (stretch, read, no sugar…) to tick it off on Home.") }

            item(key = "sleep-title") { SectionTitle("Sleep & recovery") }
            if (!vm.device.recoveryEnabled) item(key = "sleep-setup") {
                Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sleep and resting heart rate come from Health Connect (a watch, ring or phone that tracks sleep). " +
                            "Turn on Recovery in Settings to see them here.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { nav.push(Route.Settings) }, shapes = ButtonDefaults.shapes()) { Text("Open Settings") }
                    }
                }
            }
            if (sleep.points.size >= 2) item(key = "sleep") { TrendCard(sleep, Modifier.padding(bottom = 12.dp)) }
            if (heart.points.size >= 2) item(key = "heart") { TrendCard(heart, Modifier.padding(bottom = 12.dp), lowerIsBetter = true) }
            if (vm.device.recoveryEnabled && sleep.points.size < 2 && heart.points.size < 2) item(key = "sleep-empty") {
                EmptyNote("Charts appear after two nights synced from Health Connect.")
            }

            item(key = "mood-title") { SectionTitle("Mood & energy") { TextButton(onClick = { checkingIn = true }) { Text("Check in") } } }
            if (mood.points.size >= 2) item(key = "mood") { TrendCard(mood) }
            else item(key = "mood-empty") { EmptyNote("Check in from Home or here; your mood shows as a trend after two days.") }

            item(key = "body-title") { SectionTitle("Body") { TextButton(onClick = { measuring = true }) { Text("Log") } } }
            if (weight.points.size >= 2) item(key = "weight") { TrendCard(weight, Modifier.padding(bottom = 12.dp)) }
            itemsIndexed(measures, key = { _, m -> "m-${m.first.label}" }) { i, (t, lowerIsBetter) ->
                val first = t.points.first(); val last = t.points.last()
                GroupedItem(i, measures.size, supporting = { Text("${num(last.second)} ${t.unit} · ${displayDate(last.first)}") },
                    trailing = if (t.points.size >= 2) ({ ChangeChip(last.second - first.second, t.unit, lowerIsBetter) }) else null,
                ) { Text(t.label, style = MaterialTheme.typography.titleSmall) }
            }
            if (weight.points.size < 2 && measures.isEmpty()) item(key = "body-empty") { EmptyNote("Log your weight and measurements to see them change.") }

            item(key = "bp-title") { SectionTitle("Blood pressure") { TextButton(onClick = { loggingBp = true }) { Text("Log") } } }
            itemsIndexed(readings, key = { _, r -> "bp-${r.key}" }) { i, (date, bp) ->
                val cat = HealthLogic.bpCategory(bp.systolic, bp.diastolic)
                GroupedItem(i, readings.size,
                    supporting = { Text(displayDate(date) + (bp.pulse?.let { " · pulse $it" } ?: "") + if (cat.level == 3) " · seek care if it stays this high" else "") },
                    trailing = { LevelChip(cat.label, cat.level) },
                ) { Text("${bp.systolic}/${bp.diastolic} mmHg", style = MaterialTheme.typography.titleSmall) }
            }
            if (readings.isEmpty()) item(key = "bp-empty") { EmptyNote("No readings yet.") }
            else item(key = "bp-note") {
                Text("Ranges follow the ACC/AHA guideline. They describe a reading, not a diagnosis.", Modifier.padding(start = 4.dp, top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            item(key = "sym-title") { SectionTitle("Symptoms") { TextButton(onClick = { symptom = Symptom("", vm.todayKey, "", 1) }) { Text("Log") } } }
            itemsIndexed(symptoms, key = { _, s -> "s-${s.id}" }) { i, s ->
                GroupedItem(i, symptoms.size, modifier = Modifier.animateItem(), onClick = { symptom = s },
                    supporting = { Text(listOfNotNull(HealthLogic.SEVERITY[s.severity - 1], "since ${displayDate(s.date)}", s.note.takeIf { it.isNotEmpty() }).joinToString(" · "), maxLines = 2) },
                    trailing = if (s.resolved) ({ LevelChip("Resolved", 0) }) else ({
                        IconButton(onClick = { vm.saveSymptom(s.copy(resolved = true)) }) { Icon(Icons.Rounded.Check, "Mark ${s.area} resolved") }
                    }),
                ) { Text(s.area, style = MaterialTheme.typography.titleSmall) }
            }
            if (symptoms.isEmpty()) item(key = "sym-empty") { EmptyNote("Nothing logged. Log a pain or niggle to keep track of it.") }

            // Off by default: the switch is the whole section until it's turned on.
            item(key = "cycle-title") { SectionTitle("Cycle") { if (cycleOn) TextButton(onClick = { pickingPeriod = true }) { Text("Log period") } } }
            item(key = "cycle-switch") {
                GroupedItem(0, 1, onClick = { cycleOn = !cycleOn; vm.device.cycleEnabled = cycleOn },
                    supporting = { Text("Period start dates and the expected next one. Saved to health.md.") },
                    trailing = { androidx.compose.material3.Switch(cycleOn, onCheckedChange = null) }) { Text("Cycle tracking") }
            }
            if (cycleOn && cycle != null) item(key = "cycle-now") { CycleCard(cycle, Modifier.padding(top = 12.dp)) }
            if (cycleOn) {
                val recent = health.periodStarts.reversed().take(6)
                itemsIndexed(recent, key = { _, d -> "p-$d" }) { i, d ->
                    GroupedItem(i, recent.size, modifier = Modifier.animateItem().padding(top = if (i == 0) 12.dp else 0.dp),
                        trailing = { IconButton(onClick = { vm.deletePeriodStart(d) }) { Icon(Icons.Rounded.Close, "Remove ${displayDate(d)}") } },
                    ) { Text("Period started ${displayDate(d)}", style = MaterialTheme.typography.titleSmall) }
                }
                if (recent.isEmpty()) item(key = "cycle-empty") { EmptyNote("Log when your last period started; two or more make the prediction yours.") }
            }
        }
    }
    if (checkingIn) CheckInSheet(vm, vm.todayKey) { checkingIn = false }
    if (measuring) BodySheet(vm) { measuring = false }
    if (loggingBp) BloodPressureSheet(vm) { loggingBp = false }
    symptom?.let { s -> SymptomSheet(vm, s) { symptom = null } }
    med?.let { m -> MedicationSheet(vm, m) { med = null } }
    if (pickingPeriod) PastDateDialog(today, { pickingPeriod = false }) { vm.logPeriodStart(it.toString()); pickingPeriod = false }
    habit?.let { x -> HabitSheet(vm, x) { habit = null } }
}

/** Add (empty id) or edit a medication: name, dose, and the times of day it's due. */
@Composable
private fun MedicationSheet(vm: FormStore, m: Medication, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(m.name) }
    var dose by remember { mutableStateOf(m.dose) }
    var times by remember { mutableStateOf(m.times) }
    var picking by remember { mutableStateOf(false) }
    val editing = m.id.isNotEmpty()
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp)
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (editing) "Edit medication" else "Add a medication", style = MaterialTheme.typography.titleMediumEmphasized)
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            OutlinedTextField(dose, { dose = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Dose (optional)") },
                placeholder = { Text("e.g. 1 tablet, 1000 IU") }, singleLine = true)
            FieldLabel("Times")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                times.forEach { t ->
                    androidx.compose.material3.InputChip(selected = false, onClick = { times = times - t }, label = { Text(t) },
                        trailingIcon = { Icon(Icons.Rounded.Close, "Remove $t", Modifier.padding(0.dp)) })
                }
                androidx.compose.material3.AssistChip(onClick = { picking = true }, label = { Text("Add time") },
                    leadingIcon = { Icon(Icons.Rounded.Add, null) })
            }
            Button(onClick = { close { vm.saveMedication(m.copy(name = name, dose = dose, times = times)) } }, enabled = name.isNotBlank() && times.isNotEmpty(),
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (editing) TextButton(onClick = { close { vm.deleteMedication(m.id) } }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove medication") }
        }
    }
    if (picking) TimeDialog(times.lastOrNull()?.let { HealthLogic.minutes(it) } ?: 8 * 60, { picking = false }) { min ->
        times = (times + "%02d:%02d".format(min / 60, min % 60)).distinct().sorted(); picking = false
    }
}

/** Add (empty id), rename or delete a habit. */
@Composable
private fun HabitSheet(vm: FormStore, x: Habit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(x.name) }
    val editing = x.id.isNotEmpty()
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (editing) "Edit habit" else "Add a habit", style = MaterialTheme.typography.titleMediumEmphasized)
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Habit") }, singleLine = true)
            if (!editing) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Stretch", "Walk", "Read", "Meditate", "No sugar", "No alcohol", "In bed by 23:00").forEach { n -> Pill(name == n, { name = n }, label = { Text(n) }) }
            }
            Button(onClick = { close { vm.saveHabit(x.copy(name = name)) } }, enabled = name.isNotBlank(),
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (editing) TextButton(onClick = { close { vm.deleteHabit(x.id) } }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete habit") }
        }
    }
}

/** Today's place in the cycle: the day and phase, then the next expected start (or how late it is). */
@Composable
fun CycleCard(c: HealthLogic.CycleInfo, modifier: Modifier = Modifier) {
    val until = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), c.nextStart).toInt()
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.phase, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
            Text("Day ${c.day}", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(when {
                until > 1 -> "Next period around ${displayDate(c.nextStart.toString())}, in $until days"
                until == 1 -> "Next period expected tomorrow"
                until == 0 -> "Next period expected today"
                else -> "Period ${-until} day${if (until == -1) "" else "s"} later than expected"
            }, style = MaterialTheme.typography.bodyMedium)
            Text(if (c.cycles == 0) "Assumes a 28-day cycle until two periods are logged." else "${c.length}-day cycle, from your last ${c.cycles} cycle${if (c.cycles == 1) "" else "s"}. An estimate, not birth control.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lengths follow the height unit: inches for ft/in, else centimetres. */
private fun lengthUnit(vm: FormStore) = if (vm.data.prefs.units.height == "ftin") "in" else "cm"

/** A small label chip coloured by level: 0 fine, 1 watch, 2 high, 3 urgent. */
@Composable
private fun LevelChip(label: String, level: Int) {
    val c = MaterialTheme.colorScheme
    val (bg, fg) = when (level) {
        0 -> c.tertiaryContainer to c.onTertiaryContainer
        1 -> c.secondaryContainer to c.onSecondaryContainer
        2 -> c.errorContainer to c.onErrorContainer
        else -> c.error to c.onError
    }
    Surface(shape = CircleShape, color = bg, contentColor = fg) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

@Composable
private fun FieldLabel(text: String) =
    Text(text, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A number box that may stay empty (not measured). */
@Composable
private fun NumberBox(label: String, unit: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier) =
    OutlinedTextField(value, { v -> onValue(v.filter { it.isDigit() || it == '.' || it == ',' }.take(6)) }, modifier, label = { Text(label) },
        suffix = { Text(unit) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

/** The typed number, or null when empty or outside [range]. */
private fun parsed(text: String, range: ClosedFloatingPointRange<Double>) =
    jsNumber(text.replace(',', '.')).takeIf { it.isFinite() && it in range }

/** Mood and energy for [date], with an optional note. */
@Composable
fun CheckInSheet(vm: FormStore, date: String, onDismiss: () -> Unit) {
    val cur = vm.data.health.checkins[date]
    var mood by remember { mutableIntStateOf(cur?.mood ?: 3) }
    var energy by remember { mutableIntStateOf(cur?.energy ?: 3) }
    var note by remember { mutableStateOf(cur?.note.orEmpty()) }
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (date == vm.todayKey) "How are you today?" else "How were you on ${displayDate(date)}?", style = MaterialTheme.typography.titleMediumEmphasized)
            FieldLabel("Mood")
            ChoiceGroup(HealthLogic.MOODS.mapIndexed { i, l -> i + 1 to l }, mood, { mood = it })
            FieldLabel("Energy")
            ChoiceGroup(HealthLogic.ENERGY.mapIndexed { i, l -> i + 1 to l }, energy, { energy = it })
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") }, singleLine = true)
            Button(onClick = { close { vm.saveCheckIn(date, CheckIn(mood, energy, note)) } }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
        }
    }
}

/** Today's weight and measurements. Empty boxes were not measured; the last value shows as a hint. */
@Composable
private fun BodySheet(vm: FormStore, onDismiss: () -> Unit) {
    val date = vm.todayKey
    val h = vm.data.health
    val cur = h.body[date]
    fun last(pick: (BodyDay) -> Double?) = h.body.toSortedMap().values.mapNotNull(pick).lastOrNull()
    fun text(v: Double?) = v?.let { num(it) }.orEmpty()
    var weight by remember { mutableStateOf(text(cur?.weight)) }
    var waist by remember { mutableStateOf(text(cur?.waist)) }
    var chest by remember { mutableStateOf(text(cur?.chest)) }
    var arms by remember { mutableStateOf(text(cur?.arms)) }
    var fat by remember { mutableStateOf(text(cur?.bodyFat)) }
    val w = vm.data.prefs.units.weight
    val len = lengthUnit(vm)
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Body · today", style = MaterialTheme.typography.titleMediumEmphasized)
            val hint = listOfNotNull(last { it.weight }?.let { "weight ${num(it)} $w" }, last { it.waist }?.let { "waist ${num(it)} $len" })
            if (hint.isNotEmpty()) Text("Last: " + hint.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberBox("Weight", w, weight, { weight = it }, Modifier.weight(1f))
                NumberBox("Body fat", "%", fat, { fat = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberBox("Waist", len, waist, { waist = it }, Modifier.weight(1f))
                NumberBox("Chest", len, chest, { chest = it }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberBox("Arms", len, arms, { arms = it }, Modifier.weight(1f))
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
            Text("Today's weight also updates your profile, so calorie targets follow it.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val entry = BodyDay(parsed(weight, 20.0..1000.0), parsed(waist, 20.0..400.0), parsed(chest, 20.0..400.0), parsed(arms, 5.0..200.0), parsed(fat, 1.0..80.0))
            Button(onClick = { close { vm.saveBody(date, entry) } }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
        }
    }
}

/** Today's blood pressure and pulse; the category shows as you type. */
@Composable
private fun BloodPressureSheet(vm: FormStore, onDismiss: () -> Unit) {
    val date = vm.todayKey
    val cur = vm.data.health.bloodPressure[date]
    var sys by remember { mutableStateOf(cur?.systolic?.toString().orEmpty()) }
    var dia by remember { mutableStateOf(cur?.diastolic?.toString().orEmpty()) }
    var pulse by remember { mutableStateOf(cur?.pulse?.toString().orEmpty()) }
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Blood pressure · today", style = MaterialTheme.typography.titleMediumEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberBox("Systolic", "mmHg", sys, { sys = it }, Modifier.weight(1f))
                NumberBox("Diastolic", "mmHg", dia, { dia = it }, Modifier.weight(1f))
            }
            NumberBox("Pulse (optional)", "bpm", pulse, { pulse = it }, Modifier.fillMaxWidth())
            val s = parsed(sys, 60.0..260.0)?.toInt()
            val d = parsed(dia, 30.0..160.0)?.toInt()
            if (s != null && d != null) HealthLogic.bpCategory(s, d).let { LevelChip(it.label, it.level) }
            Button(onClick = { if (s != null && d != null) close { vm.saveBloodPressure(date, BloodPressure(s, d, parsed(pulse, 20.0..250.0)?.toInt())) } },
                enabled = s != null && d != null, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
        }
    }
}

/** Add (empty id) or edit a symptom; an existing one can be resolved, reopened or deleted. */
@Composable
private fun SymptomSheet(vm: FormStore, s: Symptom, onDismiss: () -> Unit) {
    var area by remember { mutableStateOf(s.area) }
    var severity by remember { mutableIntStateOf(s.severity) }
    var note by remember { mutableStateOf(s.note) }
    val editing = s.id.isNotEmpty()
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (editing) "Symptom · since ${displayDate(s.date)}" else "Log a symptom", style = MaterialTheme.typography.titleMediumEmphasized)
            OutlinedTextField(area, { area = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Where or what") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Head", "Neck", "Shoulder", "Back", "Elbow", "Wrist", "Knee", "Stomach").forEach { a ->
                    Pill(area == a, { area = a }, label = { Text(a) })
                }
            }
            FieldLabel("Severity")
            ChoiceGroup(HealthLogic.SEVERITY.mapIndexed { i, l -> i + 1 to l }, severity, { severity = it })
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") })
            Button(onClick = { close { vm.saveSymptom(s.copy(area = area, severity = severity, note = note)) } }, enabled = area.isNotBlank(),
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (editing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { close { vm.saveSymptom(s.copy(area = area, severity = severity, note = note, resolved = !s.resolved)) } }) {
                    Text(if (s.resolved) "Reopen" else "Mark resolved")
                }
                TextButton(onClick = { close { vm.deleteSymptom(s.id) } },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
            }
        }
    }
}

/** Trends for the Health screen and Home (pure, tested in HealthTrendsTest). */
object HealthTrends {
    /** Hours slept per night (keyed by the wake-up date), the last [days] nights with data. */
    fun sleep(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Sleep", "h",
        h.recovery.toSortedMap().mapNotNull { (d, r) -> r.sleepMin?.takeIf { it > 0 }?.let { d to Math.round(it / 6.0) / 10.0 } }.takeLast(days))

    fun resting(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Resting heart rate", "bpm",
        h.recovery.toSortedMap().mapNotNull { (d, r) -> r.restingHr?.takeIf { it > 0 }?.let { d to it.toDouble() } }.takeLast(days))

    fun mood(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Mood", "/ 5",
        h.checkins.toSortedMap().map { (d, c) -> d to c.mood.toDouble() }.takeLast(days))

    /** One body measurement over time (every date it was measured). */
    fun body(h: HealthLog, label: String, unit: String, pick: (BodyDay) -> Double?) = WorkoutLogic.Trend(label, unit,
        h.body.toSortedMap().mapNotNull { (d, b) -> pick(b)?.let { d to it } })

    /** "7h 20m". */
    fun duration(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}m"
}
