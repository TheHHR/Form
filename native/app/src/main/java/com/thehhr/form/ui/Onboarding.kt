@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.HealthSync
import kotlinx.coroutines.launch

/**
 * The whole first run as one flow: intro, folder, then setup (Health Connect, body, goal, training, look). Setup
 * starts once the picked folder's vault is open, so each choice saves straight into it; a folder that already has
 * Form data skips setup (see FormStore.load). Skip ends setup early; everything stays editable in Settings.
 */
@Composable
fun WelcomeScreen(vm: FormStore) {
    val error = (vm.status as? com.thehhr.form.Status.Error)?.message
    var step by rememberSaveable { mutableIntStateOf(0) }
    val ready = vm.status == com.thehhr.form.Status.Ready
    // The vault opening moves past the folder step; losing it (error / permission) goes back to it.
    androidx.compose.runtime.LaunchedEffect(ready, error) {
        if (ready && step < 2) step = 2
        if (!ready && step > 1 || error != null) step = 1
    }
    androidx.activity.compose.BackHandler(step == 1 && !ready || step > 2) { step-- }
    StepFrame(step, 7, onSkip = if (step >= 2) vm::finishOnboarding else null) { s ->
        when (s) {
            0 -> IntroStep { step = 1 }
            1 -> FolderStep(vm, error, loading = vm.status == com.thehhr.form.Status.Loading)
            2 -> HealthStep(vm) { step = 3 }
            3 -> BodyStep(vm) { step = 4 }
            4 -> GoalStep(vm) { step = 5 }
            5 -> TrainingStep(vm) { step = 6 }
            else -> LookStep(vm, vm::finishOnboarding)
        }
    }
}

/** Dots + Skip on top, the step sliding in from the side it comes from. */
@Composable
private fun StepFrame(step: Int, count: Int, onSkip: (() -> Unit)?, content: @Composable (Int) -> Unit) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            StepDots(step, count, Modifier.weight(1f))
            if (onSkip != null) TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onSkip) { Text("Skip") }
        }
        AnimatedContent(step, Modifier.weight(1f), transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (slideInHorizontally(spatial) { it / 3 * dir } + fadeIn(fade)) togetherWith (slideOutHorizontally(spatial) { -it / 3 * dir } + fadeOut(fade))
        }, label = "onboarding") { s -> content(s) }
    }
}

/** Page dots: the current one stretches into a pill. */
@Composable
private fun StepDots(current: Int, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.semantics { contentDescription = "Step ${current + 1} of $count" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 28.dp else 8.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dot")
            Box(Modifier.size(w, 8.dp).clip(CircleShape).background(
                if (i <= current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest))
        }
    }
}

@Composable
private fun Hero(icon: ImageVector, shape: androidx.graphics.shapes.RoundedPolygon) {
    Box(Modifier.size(120.dp).clip(shape.toShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun StepPage(content: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) { content() }
        Spacer(Modifier.height(16.dp))
        actions()
    }
}

/** Setup page: a small shape-badge header, then settings controls (top-aligned and scrolling), then Continue. */
@Composable
private fun FormPage(icon: ImageVector, shape: androidx.graphics.shapes.RoundedPolygon, title: String, body: String, next: String = "Continue",
                     onNext: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Small badge beside the title: these pages are controls, so the header stays short.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(shape.toShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(16.dp))
                Text(title, style = MaterialTheme.typography.headlineSmallEmphasized)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(16.dp))
        BigButton(next, onNext)
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 4.dp, top = 4.dp))

@Composable
private fun BodyStep(vm: FormStore, onNext: () -> Unit) = FormPage(Icons.Rounded.Person, MaterialShapes.Cookie9Sided, "About you",
    "Used to work out your daily calories, protein and water.", onNext = onNext) {
    val prefs = vm.data.prefs
    val u = prefs.units
    if (!vm.unitsLocked) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ChoiceGroup(listOf("kg" to "kg", "lb" to "lb"), u.weight, { vm.setPrefs(vm.data.prefs.copy(units = u.copy(weight = it))) }, Modifier.weight(1f))
            ChoiceGroup(listOf("cm" to "cm", "ftin" to "ft / in"), u.height, { vm.setPrefs(vm.data.prefs.copy(units = u.copy(height = it))) }, Modifier.weight(1f))
        }
    }
    ChoiceGroup(listOf("m" to "Male", "f" to "Female"), if (vm.data.profile.sex == "f") "f" else "m", { vm.setProfile(vm.data.profile.copy(sex = it)) })
    BodySliders(vm, compact = true)
}

@Composable
private fun GoalStep(vm: FormStore, onNext: () -> Unit) = FormPage(Icons.Rounded.Flag, MaterialShapes.Clover4Leaf, "Your goal",
    "How active you are and where you're headed. Your targets update as you go.", onNext = onNext) {
    val p = vm.data.profile
    Column {
        StopSliderItem(0, 3, "Activity", ACTIVITY, p.activity) { vm.setProfile(vm.data.profile.copy(activity = it)) }
        StopSliderItem(1, 3, "Calories", STRATEGY, p.strategy) { vm.setProfile(vm.data.profile.copy(strategy = it)) }
        StopSliderItem(2, 3, "Protein", PROTEIN, p.proteinRate) { vm.setProfile(vm.data.profile.copy(proteinRate = it)) }
    }
    // Live result of the choices above.
    val t = com.thehhr.form.data.Fuel.effective(vm.data.profile, vm.data.prefs.units)
    androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text("Your daily targets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("${com.thehhr.form.data.jsRound(t.cals)} kcal", style = MaterialTheme.typography.headlineMediumEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("${com.thehhr.form.data.jsRound(t.p)} g protein · ${com.thehhr.form.data.jsRound(t.c)} g carbs · ${com.thehhr.form.data.jsRound(t.f)} g fat · " +
                "${com.thehhr.form.data.jsRound(t.water)} ml water", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun TrainingStep(vm: FormStore, onNext: () -> Unit) = FormPage(Icons.Rounded.FitnessCenter, MaterialShapes.Cookie12Sided, "Your training",
    "Rest times, and the equipment you have: exercises for the rest are hidden.", onNext = onNext) {
    val prefs = vm.data.prefs
    Label("Week starts on")
    ChoiceGroup(listOf(1 to "Mon", 6 to "Sat", 0 to "Sun"), prefs.weekStart, { vm.setPrefs(vm.data.prefs.copy(weekStart = it)) })
    Column {
        OnboardingSwitch(0, 3, "Rest timer", "Countdown after each set", prefs.restEnabled) { vm.setPrefs(vm.data.prefs.copy(restEnabled = it)) }
        RestSliders(vm, 1, 3, compact = true)
    }
    EquipmentItem(vm) // names the presets below; its sheet has the per-type list (inline it was taller than the screen)
    EquipmentPicker(vm, showTypes = false)
}

@Composable
private fun LookStep(vm: FormStore, onDone: () -> Unit) = FormPage(Icons.Rounded.Palette, MaterialShapes.Flower, "Make it yours",
    "Theme and accent colour. Both are in Settings later.", next = "Start training", onNext = onDone) {
    Label("Theme")
    ChoiceGroup(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), vm.themeMode, { vm.updateTheme(mode = it) })
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        OnboardingSwitch(0, 1, "Wallpaper colors", "Use your phone's Material You palette instead of the accent", vm.dynamicColor) { vm.updateTheme(dynamic = it) }
    }
    Label("Accent")
    AccentPicker(vm)
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight)) {
        Text(text, style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun IntroStep(onNext: () -> Unit) = StepPage({
    Hero(Icons.Rounded.FitnessCenter, MaterialShapes.Cookie9Sided)
    Text("Welcome to Form", style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
    Text("Training, food and health in one place, kept on your phone.", style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Feature(Icons.Rounded.Timer, "Train", "Routines, a live workout with rest timers, and your records.")
    Feature(Icons.Rounded.Restaurant, "Eat", "Meals, macros and water against targets made for you.")
    Feature(Icons.Rounded.Favorite, "Feel", "Sleep, steps, mood, medication and habits, from Health Connect or by hand.")
    Feature(Icons.Rounded.Folder, "Own your data", "Everything is plain text files in a folder you choose. No account, no server.")
}) { BigButton("Get started", onNext) }

@Composable
private fun HealthStep(vm: FormStore, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val available = remember { HealthSync.available(ctx) }
    var importProfile by remember { mutableStateOf(true) }
    var sync by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val request = rememberLauncherForActivityResult(HealthSync.permissionContract()) { granted ->
        // Partial grants are fine: each feature only turns on if its own permissions came back.
        val canImport = importProfile && granted.any { it in HealthSync.profilePermissions }
        val canSync = sync && granted.containsAll(HealthSync.permissions)
        val canRecovery = recovery && granted.containsAll(HealthSync.recoveryPermissions)
        if (canImport) scope.launch { vm.message = HealthSync.importProfile(vm) } // fills the body sliders on the next page
        vm.device.healthEnabled = canSync
        vm.device.recoveryEnabled = canRecovery
        if (canRecovery) HealthSync.syncRecovery(vm)
        status = when {
            canImport || canSync || canRecovery -> null
            else -> "No permissions granted. You can connect later in Settings."
        }
        if (canImport || canSync || canRecovery) onDone()
    }
    StepPage({
        Hero(Icons.Rounded.Favorite, MaterialShapes.Clover4Leaf)
        Text("Health Connect", style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
        if (!available) {
            Text("Health Connect isn't available on this phone. You can set it up later from Settings.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            return@StepPage
        }
        Text("Optional. Form only asks for what you switch on, and you can change it any time in Settings or Health Connect.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth()) {
            OnboardingSwitch(0, 3, "Import my weight and height", "Reads your latest weight and height once, to fill your profile and targets.", importProfile) { importProfile = it }
            OnboardingSwitch(1, 3, "Sync workouts, meals and steps", "Writes finished workouts and logged meals; reads steps and active calories.", sync) { sync = it }
            OnboardingSwitch(2, 3, "Sleep, heart and vitals", "Reads sleep, resting heart rate, blood pressure and weight for the Health page.", recovery) { recovery = it }
        }
        status?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
    }) {
        if (available) BigButton(if (importProfile || sync || recovery) "Connect" else "Continue", {
            // Sync also asks for steps and active calories (the same set as Settings' switch), so Home's steps work from day one.
            val wanted = (if (importProfile) HealthSync.profilePermissions else emptySet()) +
                (if (sync) HealthSync.permissions + HealthSync.activityRequest(ctx) else emptySet()) +
                (if (recovery) HealthSync.recoveryPermissions + HealthSync.vitalsPermissions else emptySet())
            if (wanted.isEmpty()) { onDone(); return@BigButton }
            scope.launch {
                val have = HealthSync.granted(ctx)
                if (have.containsAll(wanted)) {
                    if (importProfile) vm.message = HealthSync.importProfile(vm)
                    vm.device.healthEnabled = sync
                    vm.device.recoveryEnabled = recovery
                    if (recovery) HealthSync.syncRecovery(vm)
                    onDone()
                }
                else request.launch(wanted)
            }
        })
        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(if (available) "Not now" else "Continue") }
    }
}

@Composable
private fun OnboardingSwitch(index: Int, count: Int, title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    GroupedItem(index, count, onClick = { onChange(!checked) }, supporting = { Text(body) },
        trailing = { androidx.compose.material3.Switch(checked, onCheckedChange = null) }) { Text(title) }
}

@Composable
private fun FolderStep(vm: FormStore, error: String?, loading: Boolean) = StepPage({
    Hero(Icons.Rounded.Folder, MaterialShapes.Cookie9Sided)
    Text("Choose your Form folder", style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
    Text(
        "Form keeps everything in plain .md files in a folder you pick: routines, meals, training logs, " +
            "nutrition diary, health and settings. Pick your existing folder to keep your data, or an empty one to start fresh. " +
            "Skip it and Form makes a Form folder in Documents.",
        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (error != null) Text(error, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
}) {
    if (loading) Box(Modifier.fillMaxWidth().height(ButtonDefaults.MediumContainerHeight), contentAlignment = Alignment.Center) {
        androidx.compose.material3.LoadingIndicator()
    } else {
        FolderPicker(vm) { launch -> BigButton("Pick folder", launch) }
        TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = vm::useLocalFolder, modifier = Modifier.fillMaxWidth()) { Text("Skip, use Documents/Form") }
    }
}

