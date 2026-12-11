@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.thehhr.form.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import com.thehhr.form.data.Medication
import com.thehhr.form.data.Habit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.jsNumber

/**
 * Health, opened from Home's Activity card on the day it showed. The day comes first: steps, sleep and mood (each one
 * can be corrected by hand, since Health Connect gets them wrong sometimes), the doses to take and the habits to tick.
 * Then the trends, then the logs: body, blood pressure, symptoms and cycle.
 */
@Composable
fun HealthScreen(vm: FormStore, nav: Nav, startDate: String) {
    var date by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startDate) }
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    val ld = java.time.LocalDate.parse(date)
    val isToday = date == vm.todayKey
    val health = vm.data.health
    val units = vm.data.prefs.units
    val length = lengthUnit(vm)
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var checkingIn by remember { mutableStateOf(false) }
    var entering by remember { mutableStateOf<String?>(null) } // "steps", "burn" or "rhr": the number being entered by hand
    var editingSleep by remember { mutableStateOf(false) }
    var measuring by remember { mutableStateOf(false) }
    var loggingBp by remember { mutableStateOf(false) }
    var symptom by remember { mutableStateOf<Symptom?>(null) } // an empty id adds a new one
    var med by remember { mutableStateOf<Medication?>(null) } // likewise
    var habit by remember { mutableStateOf<Habit?>(null) }
    val today = java.time.LocalDate.now()
    var cycleOn by remember { mutableStateOf(vm.device.cycleEnabled) }
    var remind by remember { mutableStateOf(vm.device.medReminders) }
    // Re-checked on every return (the user may have allowed notifications in system settings meanwhile).
    var notificationsOk by remember { mutableStateOf(true) }
    var exactOk by remember { mutableStateOf(true) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        notificationsOk = com.thehhr.form.MedReminders.allowed(ctx)
        exactOk = com.thehhr.form.Alarms.exactAllowed(ctx)
        onPauseOrDispose { }
    }
    val activity = androidx.activity.compose.LocalActivity.current
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        notificationsOk = ok || com.thehhr.form.MedReminders.allowed(ctx)
        // A first "Don't allow" can be asked again later; only when Android won't ask any more do system settings open.
        val canAskAgain = activity?.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS) == true
        if (!notificationsOk && !canAskAgain) openNotificationSettings(ctx)
    }
    var pickingPeriod by remember { mutableStateOf(false) }
    // The day's Health Connect activity, re-read on every return to the app (steps keep counting), as Home does. Read with
    // the day's workout windows so the burn is counted the same way as on Home.
    val kg = com.thehhr.form.data.Fuel.weightKg(vm.data.profile, vm.data.prefs.units)
    val sessions = remember(vm.data.logs, vm.data.routines, date, kg) { WorkoutLogic.daySessions(vm.data, date, kg) }
    val windows = sessions.mapNotNull { s -> s.start?.let { it to s.end!! } }
    var hc by remember(date) { mutableStateOf<com.thehhr.form.HealthSync.Activity?>(null) }
    // Sync can be on without the steps permission (switched on before it covered steps): offer Allow instead of a silent "—".
    var stepsAllowed by remember { mutableStateOf(true) }
    // Recovery switched on before it covered blood pressure and weight: offer them on the Body section.
    var vitalsAllowed by remember { mutableStateOf(true) }
    var readTick by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(date, readTick) {
        val job = scope.launch {
            if (vm.device.healthEnabled) {
                stepsAllowed = com.thehhr.form.HealthSync.stepsPermission in com.thehhr.form.HealthSync.granted(ctx)
                hc = com.thehhr.form.HealthSync.activity(ctx, ld, windows)
            }
            if (vm.device.recoveryEnabled) {
                vitalsAllowed = com.thehhr.form.HealthSync.bpPermission in com.thehhr.form.HealthSync.granted(ctx)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    val askSteps = androidx.activity.compose.rememberLauncherForActivityResult(com.thehhr.form.HealthSync.permissionContract()) { readTick++ }
    val askVitals = androidx.activity.compose.rememberLauncherForActivityResult(com.thehhr.form.HealthSync.permissionContract()) {
        // Just granted: read the last 30 days again, not only the last two.
        vm.device.vitalsBackfilled = false
        readTick++; com.thehhr.form.HealthSync.syncRecovery(vm)
    }
    var editingGoals by remember { mutableStateOf(false) }
    // Progress photos (Body): listed from the vault folder off the main thread; re-listed after an add or delete.
    var photos by remember { mutableStateOf<List<Pair<String, android.net.Uri>>>(emptyList()) }
    var photoTick by remember { mutableIntStateOf(0) }
    var viewing by remember { mutableStateOf<Pair<String, android.net.Uri>?>(null) }
    androidx.compose.runtime.LaunchedEffect(photoTick) { photos = vm.photos() }
    fun savePhoto(uri: android.net.Uri) {
        scope.launch {
            val jpeg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.thehhr.form.data.AiVision.loadUpright(ctx, uri) }
            if (jpeg == null) { vm.message = "Couldn't read that photo"; return@launch }
            if (vm.addPhoto(jpeg)) { photoTick++; vm.message = "Photo saved" }
        }
    }
    val cameraUri = remember { com.thehhr.form.data.AiVision.photoUri(ctx) }
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        if (ok) savePhoto(cameraUri)
    }
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::savePhoto)
    }
    val stepGoal = HealthLogic.stepGoal(health)
    val sleepGoal = HealthLogic.sleepGoal(health)
    val entered = health.manual[date]
    val hcSteps = hc?.steps
    val steps = entered?.steps?.toLong() ?: hcSteps
    val counted = com.thehhr.form.HealthSync.burned(sessions, hc).first // Health Connect plus Form's workouts, as on Home
    val burn = entered?.kcalBurned?.toDouble() ?: counted.takeIf { hc != null || sessions.isNotEmpty() }
    val night = HealthLogic.night(health, date)
    val resting = HealthLogic.restingHr(health, date)
    val checkIn = health.checkins[date]
    val doses = HealthLogic.dosesOn(health.medications, health.doses, date)
    val done = health.habitDays[date].orEmpty()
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
        // Three sections, like Plans: Today (the day: values, doses, habits), Trends (charts) and Body (logs and records).
        Column(Modifier.padding(pad).fillMaxSize()) {
            ChoiceGroup(listOf(0 to "Today", 1 to "Trends", 2 to "Body"), section, { section = it }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            val slide = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            androidx.compose.animation.AnimatedContent(section, Modifier.weight(1f), transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (androidx.compose.animation.slideInHorizontally(slide) { it / 4 * dir } + androidx.compose.animation.fadeIn(fade)) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(slide) { -it / 4 * dir } + androidx.compose.animation.fadeOut(fade))
            }, label = "healthSection") { shown ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            if (shown == 0) {
            item(key = "nav") {
                PeriodNav(if (isToday) "Today" else displayDate(date), "day", { date = ld.minusDays(1).toString() },
                    { date = ld.plusDays(1).toString() }, !isToday, onLabel = { date = vm.todayKey })
            }
            // The day as one segmented group. Every measured value says where it came from and can be corrected by hand.
            item(key = "day") {
                val showCycle = cycleOn && isToday && cycle != null
                val ready = remember(health, vm.data.logs, date) { HealthLogic.readiness(health, vm.data.logs, ld) }
                val rows = 5 + (if (showCycle) 1 else 0) + (if (ready != null) 1 else 0)
                var i = 0
                Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
                    // Readiness first: sleep and resting heart rate against your own last two weeks (an estimate).
                    if (ready != null) GroupedItem(i++, rows, leading = { HealthBadge(Icons.Rounded.Bolt, highlighted = ready.level == 1) },
                        supporting = { Text(ready.reasons.joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { "Sleep and resting heart rate look like your usual" }) },
                        trailing = { LevelChip(when (ready.level) { 1 -> "Go"; -1 -> "Easy"; else -> "Steady" }, when (ready.level) { 1 -> 0; -1 -> 2; else -> 1 }) },
                    ) { RollingText(ready.label, ready.level.toDouble(), style = MaterialTheme.typography.titleMediumEmphasized) }
                    GroupedItem(i++, rows, onClick = { entering = "steps" }, leading = { HealthBadge(Icons.AutoMirrored.Rounded.DirectionsWalk) },
                        supporting = { Column {
                            Text(when {
                                entered?.steps != null -> "Entered by you" + (hcSteps?.let { " · Health Connect: ${"%,d".format(it)}" } ?: "")
                                steps != null -> "From Health Connect · goal ${"%,d".format(stepGoal)}"
                                vm.device.healthEnabled && !stepsAllowed -> "Allow Health Connect to count them, or tap to enter"
                                else -> "Not recorded · tap to enter"
                            })
                            if (steps != null) GoalBar(steps.toFloat() / stepGoal)
                        } },
                        trailing = {
                            if (vm.device.healthEnabled && !stepsAllowed && steps == null)
                                FilledTonalButton(onClick = { askSteps.launch(com.thehhr.form.HealthSync.activityRequest(ctx)) }, shapes = ButtonDefaults.shapes()) { Text("Allow") }
                            else EditIcon("Edit steps") { entering = "steps" }
                        },
                    ) { RollingText(steps?.let { "${"%,d".format(it)} steps" } ?: "Steps", (steps ?: 0L).toDouble(), style = MaterialTheme.typography.titleMediumEmphasized) }
                    GroupedItem(i++, rows, onClick = { entering = "burn" }, leading = { HealthBadge(Icons.Rounded.LocalFireDepartment) },
                        supporting = { Text(when {
                            entered?.kcalBurned != null -> "Entered by you · counted ${com.thehhr.form.data.jsRound(counted)} kcal"
                            // The parts, so the number can be checked: Health Connect's active calories outside workouts, plus each workout's.
                            burn != null -> {
                                val inWorkouts = sessions.sumOf { s -> s.start?.let { hc?.during?.get(it) } ?: 0.0 }
                                val outside = ((hc?.activeKcal ?: 0.0) - inWorkouts).coerceAtLeast(0.0)
                                val workouts = burn - outside
                                listOfNotNull(hc?.activeKcal?.let { "Health Connect ${com.thehhr.form.data.jsRound(outside)}" },
                                    if (sessions.isNotEmpty()) "workouts ${com.thehhr.form.data.jsRound(workouts)}" else null).joinToString(" + ")
                            }
                            else -> "Not recorded · tap to enter"
                        }) },
                        trailing = { EditIcon("Edit calories burned") { entering = "burn" } },
                    ) { RollingText(burn?.let { "${com.thehhr.form.data.jsRound(it)} kcal burned" } ?: "Calories burned", burn ?: 0.0, style = MaterialTheme.typography.titleMediumEmphasized) }
                    GroupedItem(i++, rows, onClick = { editingSleep = true }, leading = { HealthBadge(Icons.Rounded.Bedtime) },
                        supporting = { Column {
                            Text(night?.let { n ->
                                listOfNotNull(n.bedtime?.let { b -> n.wake?.let { w -> "$b – $w" } }, if (n.entered) "entered by you" else "from Health Connect",
                                    "goal ${HealthTrends.duration(sleepGoal)}").joinToString(" · ").replaceFirstChar { it.uppercase() }
                            } ?: "Not recorded · tap to enter")
                            night?.let { GoalBar(it.minutes.toFloat() / sleepGoal) }
                        } },
                        trailing = { EditIcon("Edit sleep") { editingSleep = true } },
                    ) { RollingText(night?.let { "${HealthTrends.duration(it.minutes)} sleep" } ?: "Sleep", (night?.minutes ?: 0).toDouble(), style = MaterialTheme.typography.titleMediumEmphasized) }
                    GroupedItem(i++, rows, onClick = { entering = "rhr" }, leading = { HealthBadge(Icons.Rounded.MonitorHeart) },
                        supporting = { Text(when {
                            resting == null -> "Not recorded · tap to enter"
                            resting.second -> "Entered by you" + (health.recovery[date]?.restingHr?.let { " · Health Connect: $it bpm" } ?: "")
                            else -> "From Health Connect"
                        }) },
                        trailing = { EditIcon("Edit resting heart rate") { entering = "rhr" } },
                    ) { RollingText(resting?.let { "${it.first} bpm resting" } ?: "Resting heart rate", (resting?.first ?: 0).toDouble(), style = MaterialTheme.typography.titleMediumEmphasized) }
                    GroupedItem(i++, rows, onClick = { checkingIn = true }, leading = { HealthBadge(Icons.Rounded.Mood) },
                        supporting = { Text(checkIn?.let { c -> "Energy ${HealthLogic.ENERGY[c.energy - 1].lowercase()}" + if (c.note.isNotEmpty()) " · ${c.note}" else "" }
                            ?: "Mood and energy, in two taps", maxLines = 2) },
                        trailing = {
                            if (checkIn == null) FilledTonalButton(onClick = { checkingIn = true }, shapes = ButtonDefaults.shapes()) { Text("Check in") }
                            else EditIcon("Edit check-in") { checkingIn = true }
                        },
                    ) { Text(checkIn?.let { "Feeling ${HealthLogic.MOODS[it.mood - 1].lowercase()}" } ?: if (isToday) "How are you today?" else "No check-in",
                        style = MaterialTheme.typography.titleMediumEmphasized) }
                    if (showCycle && cycle != null) GroupedItem(i++, rows, leading = { HealthBadge(Icons.Rounded.CalendarMonth) },
                        supporting = { Text("${cycle.phase} · next period ~${displayDate(cycle.nextStart.toString())}\n${HealthLogic.cycleHint(cycle.phase)}") },
                    ) { Text("Cycle day ${cycle.day}", style = MaterialTheme.typography.titleMediumEmphasized) }
                }
            }

            item(key = "goals") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { editingGoals = true }) {
                        Text("Goals · ${"%,d".format(stepGoal)} steps · ${HealthTrends.duration(sleepGoal)} sleep")
                    }
                }
            }
            // The day's doses: take one here (or from its reminder); tap a row to edit the medication.
            item(key = "med-title") { SectionTitle("Medications") { TextButton(shapes = ButtonDefaults.shapes(), onClick = { med = Medication("", "") }) { Text("Add") } } }
            itemsIndexed(doses, key = { _, d -> "dose-${d.med.id}-${d.time}" }) { i, d ->
                DoseItem(vm, date, d, i, doses.size, Modifier.animateItem()) { med = d.med }
            }
            // As-needed medications: no schedule or reminder; Take logs one now.
            val asNeeded = health.medications.filter { it.asNeeded }
            itemsIndexed(asNeeded, key = { _, m -> "prn-${m.id}" }) { i, m ->
                AsNeededItem(vm, date, m, i, asNeeded.size, Modifier.animateItem().padding(top = if (i == 0 && doses.isNotEmpty()) 12.dp else 0.dp)) { med = m }
            }
            if (health.medications.isEmpty()) item(key = "med-empty") { EmptyNote("Add a medication or supplement to take it from here, or from its reminder.", Modifier.animateItem()) }
            else {
                if (doses.isEmpty() && asNeeded.isEmpty()) item(key = "med-none") { EmptyNote("Nothing due this day.", Modifier.animateItem()) }
                item(key = "med-remind") {
                    // Reminders on but notifications blocked would fail silently, and without "Alarms & reminders" access they can
                    // come late: say so, with a way to allow each.
                    val blocked = remind && !notificationsOk
                    val late = remind && notificationsOk && !exactOk
                    GroupedItem(0, 1, modifier = Modifier.padding(top = 12.dp), onClick = { remind = !remind; vm.device.medReminders = remind; com.thehhr.form.MedReminders.schedule(ctx, vm) },
                        supporting = { Text(when {
                            blocked -> "Notifications are off for Form, so reminders can't show"
                            late -> "Turn on Alarms & reminders so they come on time"
                            else -> "A notification when a dose is due, with Taken and Snooze"
                        }, color = if (blocked || late) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified) },
                        trailing = {
                            if (blocked || late) FilledTonalButton(onClick = {
                                when {
                                    late -> com.thehhr.form.Alarms.openAccess(ctx)
                                    android.os.Build.VERSION.SDK_INT >= 33 -> askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    else -> openNotificationSettings(ctx)
                                }
                            }, shapes = ButtonDefaults.shapes()) { Text("Allow") }
                            else androidx.compose.material3.Switch(remind, onCheckedChange = null)
                        }) { Text("Reminders") }
                }
            }

            // Habits: tap one to tick it for the day; the pencil edits it.
            item(key = "habit-title") { SectionTitle("Habits") { TextButton(shapes = ButtonDefaults.shapes(), onClick = { habit = Habit("", "") }) { Text("Add") } } }
            itemsIndexed(health.habits, key = { _, x -> "habit-${x.id}" }) { i, x ->
                HabitItem(vm, date, x, i, health.habits.size, Modifier.animateItem()) { habit = x }
            }
            if (health.habits.isEmpty()) item(key = "habit-empty") { EmptyNote("Add a habit (stretch, read, no sugar…) to tick it off each day.", Modifier.animateItem()) }

            }
            if (shown == 1) {
            if (!vm.device.recoveryEnabled) item(key = "sleep-setup") {
                Card(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sleep and resting heart rate can come from Health Connect (a watch, ring or phone that tracks sleep). " +
                            "Turn on Recovery in Settings, or enter your sleep above.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { nav.push(Route.Settings) }, shapes = ButtonDefaults.shapes()) { Text("Open Settings") }
                    }
                }
            }
            if (sleep.points.size >= 2) item(key = "sleep") { TrendCard(sleep, Modifier.padding(bottom = 12.dp)) }
            if (heart.points.size >= 2) item(key = "heart") { TrendCard(heart, Modifier.padding(bottom = 12.dp), lowerIsBetter = true) }
            if (mood.points.size >= 2) item(key = "mood") { TrendCard(mood) }
            if (sleep.points.size < 2 && heart.points.size < 2 && mood.points.size < 2) item(key = "trends-empty") {
                EmptyNote("Sleep, resting heart rate and mood show as trends after two days.", Modifier.animateItem())
            }
            // Patterns in your check-ins against sleep and training (simple comparisons, not medical findings).
            val found = HealthLogic.insights(health, vm.data.logs, today)
            if (found.isNotEmpty()) item(key = "insights") {
                Card(Modifier.fillMaxWidth().animateItem().padding(top = 12.dp), shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lightbulb, null, Modifier.size(20.dp))
                            androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                            Text("What your check-ins show", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                        found.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Text("From the last 60 days. Patterns, not proof.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            // The last 7 full days in plain lines, to read here or share (with a doctor, a coach).
            item(key = "week") { WeekReportCard(vm) }

            }
            if (shown == 2) {
            item(key = "body-title") { SectionTitle("Measurements") { TextButton(shapes = ButtonDefaults.shapes(), onClick = { measuring = true }) { Text("Log") } } }
            if (vm.device.recoveryEnabled && !vitalsAllowed) item(key = "vitals-allow") {
                GroupedItem(0, 1, modifier = Modifier.animateItem().padding(bottom = 12.dp), supporting = { Text("From a blood pressure cuff or a smart scale, through Health Connect") },
                    trailing = { FilledTonalButton(onClick = { askVitals.launch(com.thehhr.form.HealthSync.vitalsPermissions) }, shapes = ButtonDefaults.shapes()) { Text("Allow") } },
                ) { Text("Blood pressure and weight", style = MaterialTheme.typography.titleMedium) }
            }
            // Weight against the profile's goal weight: a dashed goal line, and when it would be reached at the recent rate.
            if (weight.points.size >= 2) item(key = "weight") {
                val goalW = vm.data.profile.goalWeight
                val pace = remember(weight, goalW) { HealthLogic.goalPace(weight.points, goalW, today, near = if (units.weight == "lb") 0.5 else 0.25) }
                val g = "Goal ${num(goalW)} ${units.weight}"
                TrendCard(weight, Modifier.padding(bottom = 12.dp), lowerIsBetter = goalW < weight.points.last().second, goal = goalW, note = when {
                    pace == null -> g
                    pace.reached -> "$g · reached"
                    pace.eta != null -> "$g · about ${displayDate(pace.eta.toString())} at this rate"
                    else -> "$g · moving away from it lately"
                })
            }
            itemsIndexed(measures, key = { _, m -> "m-${m.first.label}" }) { i, (t, lowerIsBetter) ->
                val first = t.points.first(); val last = t.points.last()
                GroupedItem(i, measures.size, supporting = { Text("${num(last.second)} ${t.unit} · ${displayDate(last.first)}") },
                    trailing = if (t.points.size >= 2) ({ ChangeChip(last.second - first.second, t.unit, lowerIsBetter) }) else null,
                ) { Text(t.label, style = MaterialTheme.typography.titleMedium) }
            }
            if (weight.points.size < 2 && measures.isEmpty()) item(key = "body-empty") { EmptyNote("Log your weight and measurements to see them change.", Modifier.animateItem()) }

            // Progress photos: saved in the Form folder's photos (kept out of the gallery); the newest first.
            item(key = "photos-title") {
                SectionTitle("Progress photos") {
                    Row {
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                            gallery.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Text("Gallery") }
                        TextButton(shapes = ButtonDefaults.shapes(), onClick = { camera.launch(cameraUri) }) { Text("Camera") }
                    }
                }
            }
            item(key = "photos") {
                if (photos.isEmpty()) EmptyNote("Add a photo now and then to see the change. They're saved in your Form folder (photos) and kept out of the gallery.")
                else androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(photos.size, key = { photos[it].first }) { i ->
                        val p = photos[i]
                        Column(Modifier.animateItem(), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            coil3.compose.AsyncImage(model = p.second.toString(), contentDescription = "Progress photo, ${photoDay(p.first)}",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.size(width = 96.dp, height = 128.dp).clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { viewing = p })
                            Text(photoDay(p.first), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item(key = "bp-title") { SectionTitle("Blood pressure") { TextButton(shapes = ButtonDefaults.shapes(), onClick = { loggingBp = true }) { Text("Log") } } }
            itemsIndexed(readings, key = { _, r -> "bp-${r.key}" }) { i, (day, bp) ->
                val cat = HealthLogic.bpCategory(bp.systolic, bp.diastolic)
                GroupedItem(i, readings.size,
                    supporting = { Text(displayDate(day) + (bp.pulse?.let { " · pulse $it" } ?: "") + if (cat.level == 3) " · seek care if it stays this high" else "") },
                    trailing = { LevelChip(cat.label, cat.level) },
                ) { Text("${bp.systolic}/${bp.diastolic} mmHg", style = MaterialTheme.typography.titleMedium) }
            }
            if (readings.isEmpty()) item(key = "bp-empty") { EmptyNote("No readings yet.", Modifier.animateItem()) }
            else item(key = "bp-note") {
                Text("Ranges follow the ACC/AHA guideline. They describe a reading, not a diagnosis.", Modifier.padding(start = 4.dp, top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            item(key = "sym-title") { SectionTitle("Symptoms") { TextButton(shapes = ButtonDefaults.shapes(), onClick = { symptom = Symptom("", vm.todayKey, "", 1) }) { Text("Log") } } }
            itemsIndexed(symptoms, key = { _, s -> "s-${s.id}" }) { i, s ->
                GroupedItem(i, symptoms.size, modifier = Modifier.animateItem(), onClick = { symptom = s },
                    supporting = { Text(listOfNotNull(HealthLogic.SEVERITY[s.severity - 1], "since ${displayDate(s.date)}", s.note.takeIf { it.isNotEmpty() }).joinToString(" · "), maxLines = 2) },
                    trailing = if (s.resolved) ({ LevelChip("Resolved", 0) }) else ({
                        IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { vm.saveSymptom(s.copy(resolved = true)) }) { Icon(Icons.Rounded.Check, "Mark ${s.area} resolved") }
                    }),
                ) { Text(s.area, style = MaterialTheme.typography.titleMedium) }
            }
            if (symptoms.isEmpty()) item(key = "sym-empty") { EmptyNote("Nothing logged. Log a pain or niggle to keep track of it.", Modifier.animateItem()) }

            // Off by default: the switch is the whole section until it's turned on.
            item(key = "cycle-title") { SectionTitle("Cycle") { if (cycleOn) TextButton(shapes = ButtonDefaults.shapes(), onClick = { pickingPeriod = true }) { Text("Log period") } } }
            item(key = "cycle-switch") {
                GroupedItem(0, 1, onClick = { cycleOn = !cycleOn; vm.device.cycleEnabled = cycleOn },
                    supporting = { Text("Period start dates and the expected next one. Saved to health.md.") },
                    trailing = { androidx.compose.material3.Switch(cycleOn, onCheckedChange = null) }) { Text("Cycle tracking") }
            }
            if (cycleOn && cycle != null) item(key = "cycle-now") { CycleCard(cycle, Modifier.animateItem().padding(top = 12.dp)) }
            if (cycleOn) {
                val recent = health.periodStarts.reversed().take(6)
                itemsIndexed(recent, key = { _, d -> "p-$d" }) { i, d ->
                    GroupedItem(i, recent.size, modifier = Modifier.animateItem().padding(top = if (i == 0) 12.dp else 0.dp),
                        trailing = { IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = { vm.deletePeriodStart(d) }) { Icon(Icons.Rounded.Close, "Remove ${displayDate(d)}") } },
                    ) { Text("Period started ${displayDate(d)}", style = MaterialTheme.typography.titleMedium) }
                }
                if (recent.isEmpty()) item(key = "cycle-empty") { EmptyNote("Log when your last period started; two or more make the prediction yours.", Modifier.animateItem()) }
            }
            }
        }
            }
        }
    }
    if (checkingIn) CheckInSheet(vm, date) { checkingIn = false }
    if (editingGoals) GoalsSheet(vm) { editingGoals = false }
    viewing?.let { p -> PhotoViewer(p, onClose = { viewing = null }) { scope.launch { if (vm.deletePhoto(p.second)) { viewing = null; photoTick++ } } } }
    when (entering) {
        "steps" -> EnterNumberSheet("Steps · ${dayName(vm, date)}", hcSteps?.let { "Health Connect counted ${"%,d".format(it)}." }, "Steps", "steps",
            entered?.steps, 0..200_000, "Use Health Connect's count", { n -> vm.saveManual(date) { it.copy(steps = n) } },
            { vm.saveManual(date) { it.copy(steps = null) } }) { entering = null }
        "burn" -> EnterNumberSheet("Calories burned · ${dayName(vm, date)}",
            "Form counted ${com.thehhr.form.data.jsRound(counted)} kcal (Health Connect's active calories plus your workouts).", "Burned", "kcal",
            entered?.kcalBurned, 0..20_000, "Use Form's count", { n -> vm.saveManual(date) { it.copy(kcalBurned = n) } },
            { vm.saveManual(date) { it.copy(kcalBurned = null) } }) { entering = null }
        "rhr" -> EnterNumberSheet("Resting heart rate · ${dayName(vm, date)}", health.recovery[date]?.restingHr?.let { "Health Connect recorded $it bpm." },
            "Resting heart rate", "bpm", entered?.restingHr, 20..250, "Use Health Connect's", { n -> vm.saveManual(date) { it.copy(restingHr = n) } },
            { vm.saveManual(date) { it.copy(restingHr = null) } }) { entering = null }
    }
    if (editingSleep) SleepSheet(vm, date) { editingSleep = false }
    if (measuring) BodySheet(vm) { measuring = false }
    if (loggingBp) BloodPressureSheet(vm) { loggingBp = false }
    symptom?.let { s -> SymptomSheet(vm, s) { symptom = null } }
    med?.let { m -> MedicationSheet(vm, m) { med = null } }
    if (pickingPeriod) PastDateDialog(today, { pickingPeriod = false }) { vm.logPeriodStart(it.toString()); pickingPeriod = false }
    habit?.let { x -> HabitSheet(vm, x) { habit = null } }
}

/** "2026-12-05-083012" (a photo's file name) -> its date as the app writes dates. */
private fun photoDay(name: String) = displayDate(name.take(10))

/** One progress photo, full screen, with its date and Delete (asks first: a photo can't be brought back). */
@Composable
private fun PhotoViewer(p: Pair<String, android.net.Uri>, onClose: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                coil3.compose.AsyncImage(model = p.second.toString(), contentDescription = "Progress photo, ${photoDay(p.first)}",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.extraLarge))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(photoDay(p.first), Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized)
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
                    FilledTonalButton(onClick = onClose, shapes = ButtonDefaults.shapes()) { Text("Close") }
                }
            }
        }
    }
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete this photo?") },
        text = { Text("It's removed from your Form folder.") },
        confirmButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = false; onDelete() },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") } },
        dismissButton = { TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirm = false }) { Text("Cancel") } },
    )
}

/** Progress toward a daily goal under a row's text: wavy, gliding with the theme spring. */
@Composable
private fun GoalBar(fraction: Float) {
    androidx.compose.material3.LinearWavyProgressIndicator(progress = eased(fraction).let { v -> { v } }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
}

/** Daily step and sleep goals; Default clears both back to 8,000 steps and 8 hours. */
@Composable
private fun GoalsSheet(vm: FormStore, onDismiss: () -> Unit) {
    val h = vm.data.health
    var steps by remember { mutableStateOf(HealthLogic.stepGoal(h).toString()) }
    var sleepH by remember { androidx.compose.runtime.mutableDoubleStateOf(HealthLogic.sleepGoal(h) / 60.0) }
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Daily goals", style = MaterialTheme.typography.titleMediumEmphasized)
            OutlinedTextField(steps, { v -> steps = v.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), label = { Text("Steps") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            FieldLabel("Sleep (hours)")
            StepperField(sleepH, "hours of sleep", 0.5, 4.0..12.0, { sleepH = it }, Modifier.fillMaxWidth())
            val n = steps.toIntOrNull()?.takeIf { it in 100..100_000 }
            Button(onClick = { close { vm.saveGoals(n, Math.round(sleepH * 60).toInt()) } }, enabled = n != null, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            TextButton(shapes = ButtonDefaults.shapes(), onClick = { close { vm.saveGoals(null, null) } },
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally)) { Text("Use the defaults") }
        }
    }
}

/**
 * One scheduled dose: name and time, dose, taken / skipped, streak or this week's share, a refill warning, and
 * Take (or Undo) that morphs between the two. [onEdit] (the Health page) opens the medication.
 */
@Composable
fun DoseItem(vm: FormStore, date: String, d: HealthLogic.Dose, index: Int, count: Int, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val log = d.log
    val today = java.time.LocalDate.now()
    val doses = vm.data.health.doses
    val taken = HealthLogic.adherence(d.med, doses, today)
    val streak = HealthLogic.medStreak(d.med, doses, today)
    val left = HealthLogic.daysLeft(d.med)
    GroupedItem(index, count, modifier = modifier, onClick = onEdit,
        leading = { HealthBadge(Icons.Rounded.Medication, highlighted = log?.taken == true) },
        supporting = {
            Text(listOfNotNull(d.med.dose.takeIf { it.isNotBlank() },
                when { log == null -> null; log.taken -> "taken"; else -> "skipped" },
                if (streak > 1) "$streak-day streak" else taken?.let { "$it% this week" }).joinToString(" · ").ifEmpty { "Due" })
            // Running low: say so on the dose itself, a week ahead.
            if (left != null && left <= 7) Text(if (left == 0) "Out of stock · refill" else "~$left day${if (left == 1) "" else "s"} left · refill soon",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        },
        trailing = {
            val enter = popIn(); val exit = popOut() // composable specs, read here (not inside transitionSpec)
            androidx.compose.animation.AnimatedContent(log == null, transitionSpec = { enter togetherWith exit }, label = "take") { due ->
                if (due) FilledTonalButton(onClick = { vm.logDose(date, d.med.id, d.time, true) }, shapes = ButtonDefaults.shapes()) { Text("Take") }
                else TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.logDose(date, d.med.id, d.time, null) }) { Text("Undo") }
            }
        },
    ) { Text("${d.med.name} · ${d.time}", style = MaterialTheme.typography.titleMedium) }
}

/** An as-needed medication: how many today and when last, Take (logs one now) and Undo. */
@Composable
fun AsNeededItem(vm: FormStore, date: String, m: Medication, index: Int, count: Int, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val today0 = vm.data.health.doses.filter { it.date == date && it.medId == m.id && it.taken }.sortedBy { it.time }
    GroupedItem(index, count, modifier = modifier, onClick = onEdit, leading = { HealthBadge(Icons.Rounded.Medication, highlighted = today0.isNotEmpty()) },
        supporting = { Text(listOfNotNull(m.dose.takeIf { it.isNotBlank() }, "as needed",
            today0.lastOrNull()?.let { "${today0.size}× · last ${it.time}" }, m.stock?.let { "$it left" }).joinToString(" · ")) },
        trailing = {
            Row(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (today0.isNotEmpty()) TextButton(shapes = ButtonDefaults.shapes(), onClick = { vm.undoAsNeeded(date, m.id) }) { Text("Undo") }
                FilledTonalButton(onClick = { vm.takeAsNeeded(date, m.id) }, shapes = ButtonDefaults.shapes()) { Text("Take") }
            }
        },
    ) { Text(m.name, style = MaterialTheme.typography.titleMedium) }
}

/** One habit for [date]: tap to tick (the checkbox animates); [onEdit] adds a pencil (the Health page). */
@Composable
fun HabitItem(vm: FormStore, date: String, x: Habit, index: Int, count: Int, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val h = vm.data.health
    val today = java.time.LocalDate.now()
    val on = x.id in h.habitDays[date].orEmpty()
    val streak = HealthLogic.streak(x.id, h.habitDays, today)
    val week = (0..6).count { x.id in h.habitDays[today.minusDays(it.toLong()).toString()].orEmpty() }
    GroupedItem(index, count, modifier = modifier, onClick = { vm.toggleHabit(date, x.id) },
        leading = { androidx.compose.material3.Checkbox(on, onCheckedChange = null) },
        supporting = { Text(if (streak > 1) "$streak-day streak · $week of the last 7 days" else "$week of the last 7 days") },
        trailing = if (onEdit != null) ({ EditIcon("Edit ${x.name}") { onEdit() } }) else null,
    ) { Text(x.name, style = MaterialTheme.typography.titleMedium) }
}

/** Home's medication pill: the day's doses and as-needed medications, taken right here. */
@Composable
fun DosesSheet(vm: FormStore, date: String, onDismiss: () -> Unit) {
    val h = vm.data.health
    val doses = HealthLogic.dosesOn(h.medications, h.doses, date)
    val asNeeded = h.medications.filter { it.asNeeded }
    FormSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)
            .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
            Text("Medication · ${dayName(vm, date)}", Modifier.padding(start = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            doses.forEachIndexed { i, d -> DoseItem(vm, date, d, i, doses.size) }
            asNeeded.forEachIndexed { i, m -> AsNeededItem(vm, date, m, i, asNeeded.size, Modifier.padding(top = if (i == 0 && doses.isNotEmpty()) 12.dp else 0.dp)) }
            if (doses.isEmpty() && asNeeded.isEmpty()) EmptyNote("Nothing due this day.")
        }
    }
}

/** Home's habits pill: tick the day's habits right here. */
@Composable
fun HabitsSheet(vm: FormStore, date: String, onDismiss: () -> Unit) {
    val habits = vm.data.health.habits
    FormSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Habits · ${dayName(vm, date)}", Modifier.padding(start = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            habits.forEachIndexed { i, x -> HabitItem(vm, date, x, i, habits.size) }
        }
    }
}

/** A row's icon on a tonal cookie, like the day rows on Home; [highlighted] (a dose taken) uses the tertiary container. */
@Composable
private fun HealthBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, highlighted: Boolean = false) {
    val bg = if (highlighted) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (highlighted) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
    androidx.compose.foundation.layout.Box(Modifier.size(40.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(bg),
        contentAlignment = androidx.compose.ui.Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = fg) }
}

@Composable
private fun EditIcon(label: String, onClick: () -> Unit) =
    IconButton(shapes = androidx.compose.material3.IconButtonDefaults.shapes(), onClick = onClick) { Icon(Icons.Rounded.Edit, label) }

/** One number for a day entered by hand (steps, burn, resting heart rate). It replaces the counted value until cleared. */
@Composable
private fun EnterNumberSheet(title: String, counted: String?, label: String, suffix: String, current: Int?, range: IntRange, clearLabel: String,
                             onSave: (Int) -> Unit, onClear: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current?.toString().orEmpty()) }
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.imePadding().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(counted?.let { "$it What you enter replaces it for this day." } ?: "Nothing counted for this day.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(text, { v -> text = v.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(), label = { Text(label) },
                suffix = { Text(suffix) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            val n = text.toIntOrNull()?.takeIf { it in range }
            Button(onClick = { if (n != null) close { onSave(n) } }, enabled = n != null, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (current != null) TextButton(shapes = ButtonDefaults.shapes(), onClick = { close { onClear() } },
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally)) { Text(clearLabel) }
        }
    }
}

/** The night before [date] (its wake-up day): bedtime and wake time picked on the clock; the length follows. */
@Composable
fun SleepSheet(vm: FormStore, date: String, onDismiss: () -> Unit) {
    val h = vm.data.health
    val shown = HealthLogic.night(h, date)
    val hc = h.recovery[date]?.sleepMin
    var bed by remember { mutableStateOf(shown?.bedtime ?: "23:00") }
    var wake by remember { mutableStateOf(shown?.wake ?: "07:00") }
    var picking by remember { mutableStateOf<String?>(null) } // "bed" or "wake"
    val minutes = HealthLogic.sleepBetween(bed, wake)
    FormSheet(onDismissRequest = onDismiss) {
        val close = LocalSheetClose.current
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sleep · night before ${dayName(vm, date)}", style = MaterialTheme.typography.titleMediumEmphasized)
            Text(hc?.let { "Health Connect recorded ${HealthTrends.duration(it)}. What you enter replaces it for this night." }
                ?: "Nothing from Health Connect for this night.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeTile("Went to bed", bed, Modifier.weight(1f)) { picking = "bed" }
                TimeTile("Woke up", wake, Modifier.weight(1f)) { picking = "wake" }
            }
            Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                RollingText(HealthTrends.duration(minutes), minutes.toDouble(), style = MaterialTheme.typography.headlineSmallEmphasized, color = MaterialTheme.colorScheme.primary)
                Text(" asleep", style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 2.dp))
            }
            Button(onClick = { close { vm.saveManual(date) { it.copy(sleepMin = minutes, bedtime = bed, wake = wake) } } }, enabled = minutes > 0,
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (h.manual[date]?.sleepMin != null) TextButton(shapes = ButtonDefaults.shapes(),
                onClick = { close { vm.saveManual(date) { it.copy(sleepMin = null, bedtime = null, wake = null) } } },
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally)) { Text("Use Health Connect's sleep") }
        }
    }
    picking?.let { which ->
        TimeDialog(HealthLogic.minutes(if (which == "bed") bed else wake), { picking = null }) { m ->
            val t = "%02d:%02d".format(m / 60, m % 60)
            if (which == "bed") bed = t else wake = t
            picking = null
        }
    }
}

/** A tappable tonal tile with a label and a big time, for picking bedtime and wake time. */
@Composable
private fun TimeTile(label: String, time: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(time, style = MaterialTheme.typography.headlineSmallEmphasized.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** Form's notification settings in system settings. */
private fun openNotificationSettings(ctx: android.content.Context) = runCatching {
    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
}

/** "today", "yesterday" or the date, for sheet titles. */
private fun dayName(vm: FormStore, date: String) = when (date) {
    vm.todayKey -> "today"
    java.time.LocalDate.now().minusDays(1).toString() -> "yesterday"
    else -> displayDate(date)
}

/** Add (empty id) or edit a medication: name, dose, and the times of day it's due. */
@Composable
private fun MedicationSheet(vm: FormStore, m: Medication, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(m.name) }
    var dose by remember { mutableStateOf(m.dose) }
    var times by remember { mutableStateOf(m.times) }
    var asNeeded by remember { mutableStateOf(m.asNeeded) }
    var days by remember { mutableStateOf(m.days ?: (0..6).toList()) } // every day = all seven
    var stock by remember { mutableStateOf(m.stock?.toString().orEmpty()) }
    var perDose by remember { mutableIntStateOf(m.perDose) }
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
            ChoiceGroup(listOf(false to "On a schedule", true to "As needed"), asNeeded, { asNeeded = it })
            if (!asNeeded) {
                FieldLabel("Times")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    times.forEach { t ->
                        androidx.compose.material3.InputChip(selected = false, onClick = { times = times - t }, label = { Text(t) },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove $t", Modifier.padding(0.dp)) })
                    }
                    androidx.compose.material3.AssistChip(onClick = { picking = true }, label = { Text("Add time") },
                        leadingIcon = { Icon(Icons.Rounded.Add, null) })
                }
                // Days, Monday first; untick some for a medication taken only on those days. At least one stays on.
                FieldLabel("Days")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 4, 5, 6, 0).forEach { d ->
                        val on = d in days
                        Pill(on, { days = if (on) (days - d).ifEmpty { days } else (days + d).sorted() },
                            label = { Text(java.time.DayOfWeek.of(if (d == 0) 7 else d).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())) })
                    }
                }
            }
            // Optional pill count: it drops with each dose taken, and the dose row warns a week before it runs out.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedTextField(stock, { v -> stock = v.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text("Left (optional)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                StepperField(perDose.toDouble(), "per dose", 1.0, 1.0..20.0, { perDose = it.toInt() }, Modifier.weight(1f))
            }
            Text("Per dose: how many the count drops by each time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                close {
                    vm.saveMedication(m.copy(name = name, dose = dose, times = if (asNeeded) emptyList() else times, asNeeded = asNeeded,
                        days = days.takeIf { !asNeeded && it.size < 7 }, stock = stock.toIntOrNull(), perDose = perDose))
                }
            }, enabled = name.isNotBlank() && (asNeeded || times.isNotEmpty()),
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight)) {
                Text("Save", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
            }
            if (editing) TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { close { vm.deleteMedication(m.id) } }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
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
            if (editing) TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { close { vm.deleteHabit(x.id) } }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete habit") }
        }
    }
}

/** The last 7 full days as lines, with Share. Steps come from Health Connect, read once when the card shows. */
@Composable
private fun WeekReportCard(vm: FormStore) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val today = java.time.LocalDate.now()
    var steps by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (vm.device.healthEnabled) steps = (1..7).mapNotNull { i ->
            val d = today.minusDays(i.toLong())
            com.thehhr.form.HealthSync.activity(ctx, d)?.steps?.let { d.toString() to it }
        }.toMap()
    }
    val lines = HealthLogic.weekReport(vm.data, steps, today)
    val range = "${displayDate(today.minusDays(7).toString())} – ${displayDate(today.minusDays(1).toString())}"
    Card(Modifier.fillMaxWidth().padding(top = 12.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Last 7 days", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Text(range, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (lines.isNotEmpty()) FilledTonalButton(onClick = { shareText(ctx, "Form · $range", "Form · $range\n" + lines.joinToString("\n") { "• $it" }) },
                    shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp)); Text("Share") }
            }
            if (lines.isEmpty()) Text("Nothing logged in the last week yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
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
            Text(HealthLogic.cycleHint(c.phase), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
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
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { close { vm.saveSymptom(s.copy(area = area, severity = severity, note = note, resolved = !s.resolved)) } }) {
                    Text(if (s.resolved) "Reopen" else "Mark resolved")
                }
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { close { vm.deleteSymptom(s.id) } },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Delete") }
            }
        }
    }
}

/** Trends for the Health screen and Home (pure, tested in HealthTrendsTest). */
object HealthTrends {
    /** Hours slept per night (keyed by the wake-up date), the last [days] nights with data. */
    fun sleep(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Sleep", "h",
        (h.recovery.keys + h.manual.keys).sorted().mapNotNull { d -> HealthLogic.night(h, d)?.minutes?.takeIf { it > 0 }?.let { d to Math.round(it / 6.0) / 10.0 } }
            .takeLast(days))

    fun resting(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Resting heart rate", "bpm",
        (h.recovery.keys + h.manual.keys).sorted().mapNotNull { d -> HealthLogic.restingHr(h, d)?.first?.takeIf { it > 0 }?.let { d to it.toDouble() } }
            .takeLast(days))

    fun mood(h: HealthLog, days: Int = 30) = WorkoutLogic.Trend("Mood", "/ 5",
        h.checkins.toSortedMap().map { (d, c) -> d to c.mood.toDouble() }.takeLast(days))

    /** One body measurement over time (every date it was measured). */
    fun body(h: HealthLog, label: String, unit: String, pick: (BodyDay) -> Double?) = WorkoutLogic.Trend(label, unit,
        h.body.toSortedMap().mapNotNull { (d, b) -> pick(b)?.let { d to it } })

    /** "7h 20m". */
    fun duration(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}m"
}
