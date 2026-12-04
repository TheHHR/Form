@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.thehhr.form.HealthSync
import com.thehhr.form.Reminders
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.BuildConfig
import com.thehhr.form.data.Fuel
import com.thehhr.form.data.jsRound

@Composable
fun SettingsScreen(vm: FormStore, nav: Nav) {
    val prefs = vm.data.prefs
    val profile = vm.data.profile
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { FormTopBar("Settings", scroll, onBack = nav::pop) },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            item { SectionTitle("Appearance") }
            item {
                ChoiceGroup(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), vm.themeMode, { vm.updateTheme(mode = it) },
                    Modifier.padding(bottom = 12.dp))
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) item {
                Box(Modifier.padding(bottom = 12.dp)) {
                    SwitchItem(0, 1, "Wallpaper colors", "Use your phone's Material You palette instead of the accent", vm.dynamicColor) { vm.updateTheme(dynamic = it) }
                }
            }
            item { AccentPicker(vm) }
            item {
                Box(Modifier.padding(top = 12.dp)) {
                    SwitchItem(0, 1, "Floating navigation bar", "Icon-only pill instead of the bar", vm.floatingNav) { vm.useFloatingNav(it) }
                }
            }

            item { SectionTitle("Units") }
            item {
                val u = prefs.units
                // Disabled toggle groups hide the selection, so a locked choice is shown as a plain row.
                if (vm.unitsLocked) GroupedItem(0, 1, supporting = { Text("Locked once you have logs: stored values are not converted.") }) {
                    Text("${u.weight} · ${u.distance} · ${if (u.height == "ftin") "ft / in" else "cm"}", style = MaterialTheme.typography.titleMediumEmphasized)
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceGroup(listOf("kg" to "kg", "lb" to "lb"), u.weight, { vm.setPrefs(prefs.copy(units = u.copy(weight = it))) })
                    ChoiceGroup(listOf("km" to "km", "mi" to "mi"), u.distance, { vm.setPrefs(prefs.copy(units = u.copy(distance = it))) })
                    ChoiceGroup(listOf("cm" to "cm", "ftin" to "ft / in"), u.height, { vm.setPrefs(prefs.copy(units = u.copy(height = it))) })
                }
            }

            item { SectionTitle("Training") }
            item {
                Text("Week starts on", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                ChoiceGroup(listOf(1 to "Mon", 6 to "Sat", 0 to "Sun"), prefs.weekStart, { vm.setPrefs(prefs.copy(weekStart = it)) })
            }
            item { Spacer(Modifier.height(12.dp)) }
            item { EquipmentItem(vm) }
            item { Spacer(Modifier.height(12.dp)) }
            item { SwitchItem(0, 4, "Rest timer", "Countdown after each set", prefs.restEnabled) { vm.setPrefs(prefs.copy(restEnabled = it)) } }
            item { SwitchItem(1, 4, "Rest sound", "Beep when rest ends", prefs.restSound) { vm.setPrefs(prefs.copy(restSound = it)) } }
            item { RestSliders(vm, 2, 4) }

            item { SectionTitle("Reminders") }
            item { ReminderSettings(vm) }

            item { SectionTitle("Health Connect") }
            item { HealthSettings(vm) }

            item { SectionTitle("Body") }
            item { ChoiceGroup(listOf("m" to "Male", "f" to "Female"), if (profile.sex == "f") "f" else "m", { vm.setProfile(profile.copy(sex = it)) }, Modifier.padding(bottom = 12.dp)) }
            item { BodySliders(vm) }
            item { Spacer(Modifier.height(12.dp)) }
            // Same stepped sliders as the welcome screen.
            item {
                Column {
                    StopSliderItem(0, 3, "Activity", ACTIVITY, profile.activity) { vm.setProfile(vm.data.profile.copy(activity = it)) }
                    StopSliderItem(1, 3, "Calories", STRATEGY, profile.strategy) { vm.setProfile(vm.data.profile.copy(strategy = it)) }
                    StopSliderItem(2, 3, "Protein", PROTEIN, profile.proteinRate) { vm.setProfile(vm.data.profile.copy(proteinRate = it)) }
                }
            }

            item { SectionTitle("Daily targets") }
            val calc = Fuel.calculated(profile, prefs.units)
            val eff = Fuel.effective(profile, prefs.units)
            val targets = listOf("cals" to "Calories" to "kcal", "p" to "Protein" to "g", "c" to "Carbs" to "g", "f" to "Fat" to "g", "water" to "Water" to "ml")
            targets.forEachIndexed { i, (kn, unit) ->
                val (key, name) = kn
                item { TargetItem(vm, i, targets.size, key, name, unit, eff[key], calc[key]) }
            }

            item { SectionTitle("AI") }
            item { AiItem(vm) }

            item { SectionTitle("Data") }
            item {
                GroupedItem(0, 1, supporting = { Text(vm.folderName.ifEmpty { "—" }) },
                    trailing = { FolderPicker(vm) { launch -> FilledTonalButton(onClick = launch, shapes = androidx.compose.material3.ButtonDefaults.shapes()) { Text("Change") } } }) { Text("Vault folder") }
            }
            item { SectionTitle("About") }
            item { AboutItems() }
        }
    }
}

/** AI provider setup; once configured, the AI button shows on the main screen. */
@Composable
private fun AiItem(vm: FormStore) {
    var open by remember { mutableStateOf(false) }
    val c = vm.device.aiConfig
    GroupedItem(0, 1, onClick = { open = true }, supporting = {
        Text(if (vm.aiReady) "${com.thehhr.form.data.AiConfig.PROVIDERS[c.provider]?.first ?: "Custom"} · ${c.model}" else "Set up a provider to show the AI button")
    }) { Text("AI provider") }
    if (open) AiSetupSheet(c, onDismiss = { open = false }) { vm.saveAiConfig(it); open = false }
}

/** Daily target slider: follows the calculated value (Auto) until moved (Custom); "Use calculated" clears the override. */
@Composable
private fun TargetItem(vm: FormStore, index: Int, count: Int, key: String, name: String, unit: String, value: Double, calculated: Double) {
    val custom = vm.data.profile.overrides[key] != null
    val step = when (key) { "cals" -> 10.0; "water" -> 50.0; else -> 1.0 }
    // Generous but useful slider spans; Fuel.LIMITS still bounds what the vault accepts.
    val range = when (key) { "cals" -> 1000.0..5000.0; "water" -> 1000.0..6000.0; "p" -> 40.0..350.0; "c" -> 20.0..600.0; else -> 20.0..250.0 }
    fun set(v: Double?) {
        val p = vm.data.profile
        vm.setProfile(p.copy(overrides = if (v == null) p.overrides - key else p.overrides + (key to jsRound(v).toDouble())))
    }
    SliderItem(index, count, name, jsRound(value).toDouble(), range, step, { "${jsRound(it)} $unit" }, onSet = { set(it) }, footer = {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (custom) "Custom · calculated ${jsRound(calculated)} $unit" else "Auto, from your body and goal", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.animation.AnimatedVisibility(custom,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally()) {
                TextButton(onClick = { set(null) }) { Text("Use calculated") }
            }
        }
    })
}

/** Settings row for the equipment the user has; opens [EquipmentPicker] in a sheet. */
@Composable
fun EquipmentItem(vm: FormStore) {
    var open by remember { mutableStateOf(false) }
    GroupedItem(0, 1, onClick = { open = true }, supporting = { Text(equipmentSummary(vm.catalog.equipmentOptions, vm.data.prefs.hiddenEquipment)) }) {
        Text("Equipment I have")
    }
    if (open) FormSheet(onDismissRequest = { open = false }) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Equipment I have", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(start = 4.dp))
            Text("Exercises for equipment you turn off are hidden from the library and AI routines.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            EquipmentPicker(vm)
        }
    }
}

@Composable
private fun ReminderSettings(vm: FormStore) {
    val ctx = LocalContext.current
    var enabled by remember { mutableStateOf(vm.data.prefs.workoutReminder) }
    var minutes by remember { mutableIntStateOf(vm.device.reminderMinutes) }
    var picking by remember { mutableStateOf(false) }
    fun apply() { Reminders.schedule(ctx, vm.device); com.thehhr.form.FormCalendar.sync(vm) }
    SwitchItem(0, 3, "Workout reminder", "On days with scheduled routine, unless you already trained", enabled) {
        enabled = it; vm.setPrefs(vm.data.prefs.copy(workoutReminder = it)) // syncs the device copy and re-arms
    }
    GroupedItem(1, 3, onClick = { picking = true },
        trailing = { Text("%02d:%02d".format(minutes / 60, minutes % 60), style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary) }) {
        Text("Reminder time")
    }
    CalendarSwitch(vm)
    if (picking) {
        val state = rememberTimePickerState(minutes / 60, minutes % 60, android.text.format.DateFormat.is24HourFormat(ctx))
        // M3 time picker dialog: clock dial, or type the time (toggle at the bottom left).
        var mode by remember { mutableStateOf(androidx.compose.material3.TimePickerDisplayMode.Picker) }
        androidx.compose.material3.TimePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = {
                minutes = state.hour * 60 + state.minute; vm.device.reminderMinutes = minutes; apply(); picking = false
            }) { Text("Set") } },
            title = { androidx.compose.material3.TimePickerDialogDefaults.Title(displayMode = mode) },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
            modeToggleButton = {
                androidx.compose.material3.TimePickerDialogDefaults.DisplayModeToggle(onDisplayModeChange = {
                    mode = if (mode == androidx.compose.material3.TimePickerDisplayMode.Picker) androidx.compose.material3.TimePickerDisplayMode.Input
                    else androidx.compose.material3.TimePickerDisplayMode.Picker
                }, displayMode = mode)
            },
        ) { if (mode == androidx.compose.material3.TimePickerDisplayMode.Picker) TimePicker(state) else androidx.compose.material3.TimeInput(state) }
    }
}

/** The weekly schedule as an on-device "Form" calendar (see FormCalendar); asks for calendar access when turned on. */
@Composable
private fun CalendarSwitch(vm: FormStore) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(vm.device.calendarSync && com.thehhr.form.FormCalendar.granted(ctx)) }
    fun enable() {
        on = true; vm.device.calendarSync = true; vm.device.calendarSig = null // force a full write
        com.thehhr.form.FormCalendar.sync(vm)
        vm.message = if (vm.data.schedule.isEmpty()) "Form calendar added. Schedule routines on Plans to fill it." else "Schedule added to the Form calendar"
    }
    val ask = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.isNotEmpty() && r.values.all { it }) enable() else vm.message = "Calendar access not granted"
    }
    SwitchItem(2, 3, "Show in calendar", "A Form calendar with your weekly schedule, at the reminder time", on) {
        if (!it) { on = false; vm.device.calendarSync = false; com.thehhr.form.FormCalendar.remove(vm) }
        else if (com.thehhr.form.FormCalendar.granted(ctx)) enable() else ask.launch(com.thehhr.form.FormCalendar.permissions)
    }
}

@Composable
private fun HealthSettings(vm: FormStore) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(vm.device.healthEnabled) }
    val available = remember { HealthSync.available(ctx) }
    val request = rememberLauncherForActivityResult(HealthSync.permissionContract()) { granted ->
        val ok = granted.containsAll(HealthSync.permissions)
        enabled = ok; vm.device.healthEnabled = ok
        vm.message = if (ok) "Health Connect connected" else "Health Connect permissions not granted"
    }
    if (!available) {
        GroupedItem(0, 1, supporting = { Text("Install or update Health Connect to sync workouts and meals.") }) { Text("Health Connect not available") }
        return
    }
    SwitchItem(0, 4, "Sync to Health Connect", "Write finished workouts and logged meals and show steps", enabled) { on ->
        if (!on) { enabled = false; vm.device.healthEnabled = false }
        else scope.launch {
            val want = HealthSync.permissions + HealthSync.activityRequest(ctx)
            if (HealthSync.granted(ctx).containsAll(want)) { enabled = true; vm.device.healthEnabled = true }
            else request.launch(want)
        }
    }
    var recovery by remember { mutableStateOf(vm.device.recoveryEnabled) }
    val requestRecovery = rememberLauncherForActivityResult(HealthSync.permissionContract()) { granted ->
        val ok = granted.containsAll(HealthSync.recoveryPermissions)
        recovery = ok; vm.device.recoveryEnabled = ok
        if (ok) HealthSync.syncRecovery(vm)
        vm.message = if (ok) "Recovery connected" else "Recovery permissions not granted"
    }
    SwitchItem(1, 4, "Recovery", "Sleep, resting heart rate and heart rate in workouts, saved to health.md", recovery) { on ->
        if (!on) { recovery = false; vm.device.recoveryEnabled = false }
        else scope.launch {
            if (HealthSync.granted(ctx).containsAll(HealthSync.recoveryPermissions)) { recovery = true; vm.device.recoveryEnabled = true; HealthSync.syncRecovery(vm) }
            else requestRecovery.launch(HealthSync.recoveryPermissions)
        }
    }
    var cycle by remember { mutableStateOf(vm.device.cycleEnabled) }
    SwitchItem(2, 4, "Cycle tracking", "Off by default. Period start dates are saved to health.md", cycle) { on ->
        cycle = on; vm.device.cycleEnabled = on
    }
    val askProfile = rememberLauncherForActivityResult(HealthSync.permissionContract()) { granted ->
        if (granted.any { it in HealthSync.profilePermissions }) scope.launch { vm.message = HealthSync.importProfile(vm) }
        else vm.message = "Health Connect access not granted"
    }
    GroupedItem(3, 4, onClick = {
        scope.launch {
            if (HealthSync.granted(ctx).any { it in HealthSync.profilePermissions }) vm.message = HealthSync.importProfile(vm)
            else askProfile.launch(HealthSync.profilePermissions)
        }
    }, supporting = { Text("Fill current weight and height from your latest records") }) { Text("Import weight and height") }
}

@Composable
private fun SwitchItem(index: Int, count: Int, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    GroupedItem(index, count, onClick = { onChange(!checked) }, supporting = { Text(subtitle) },
        trailing = { Switch(checked, onCheckedChange = null) }) { Text(title) }
}

/** Last update check this process, so reopening Settings doesn't hit GitHub again. */
private object UpdateState { var result by mutableStateOf<com.thehhr.form.data.Updates.Release?>(null); var checked by mutableStateOf(false) }

/** Version with an update check (GitHub releases), plus GitHub and Donate links. */
@Composable
private fun AboutItems() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    fun open(url: String) = runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    fun check() {
        checking = true
        scope.launch {
            UpdateState.result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.thehhr.form.data.Updates.latest() }
            UpdateState.checked = true; checking = false
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!UpdateState.checked) check() }
    val latest = UpdateState.result
    val newer = latest != null && com.thehhr.form.data.Updates.isNewer(latest.version, BuildConfig.VERSION_NAME)
    Column {
        GroupedItem(0, 3,
            supporting = {
                Text(when {
                    checking -> "Checking for updates…"
                    newer -> "Version ${latest!!.version} is available"
                    UpdateState.checked && latest == null -> "Couldn't check for updates (offline?)"
                    UpdateState.checked -> "You're up to date"
                    else -> "Native · Kotlin + Compose"
                }, color = if (newer) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified)
            },
            trailing = {
                if (newer) androidx.compose.material3.Button(onClick = { open(latest!!.apkUrl ?: latest.pageUrl) }, shapes = androidx.compose.material3.ButtonDefaults.shapes()) { Text("Download") }
                else FilledTonalButton(onClick = ::check, enabled = !checking, shapes = androidx.compose.material3.ButtonDefaults.shapes()) { Text("Check") }
            },
        ) { Text("Form ${BuildConfig.VERSION_NAME}") }
        // Links read like the other rows; the trailing arrow says "opens in the browser".
        val external = @androidx.compose.runtime.Composable { Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Opens in browser", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        GroupedItem(1, 3, onClick = { open(com.thehhr.form.data.Updates.REPO) },
            supporting = { Text("Source code, releases and issues") }, trailing = external) { Text("GitHub") }
        GroupedItem(2, 3, onClick = { open(com.thehhr.form.data.Updates.DONATE) },
            supporting = { Text("Support development") }, trailing = external) { Text("Donate") }
        androidx.compose.material3.TextButton(onClick = { open("https://github.com/TheHHR") }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp)) {
            Text("Made by TheHHR", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
