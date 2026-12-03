@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.thehhr.form.FormStore
import com.thehhr.form.data.ActiveWorkout
import com.thehhr.form.data.RoutineItem
import com.thehhr.form.data.SetRow
import com.thehhr.form.data.WorkoutLogic
import kotlinx.coroutines.delay

@Composable
fun WorkoutTab(vm: FormStore, nav: Nav) {
    val w = vm.workout
    // Starting or finishing a workout cross-fades between the two screens.
    androidx.compose.animation.Crossfade(w == null, animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "workout") { idle ->
        val cur = vm.workout
        if (idle || cur == null) StartWorkout(vm, nav) else ActiveWorkoutView(vm, nav, cur)
    }
    vm.finished?.let { WorkoutSummarySheet(vm, it) }
}

@Composable
private fun StartWorkout(vm: FormStore, nav: Nav) {
    val today = vm.todaysRoutine()
    val routines = vm.data.routines.filter { it.liked }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)) {
        item {
            Card(
                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Today", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                            Text(today?.name ?: "Rest day", style = MaterialTheme.typography.headlineMediumEmphasized)
                            Text(
                                if (today != null) "${today.items.size} exercises" else "Nothing scheduled. Start any routine, or plan your week.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // With a routine today the ▶ badge is a real button (it looked like one); on a rest day it's decoration.
                        if (today != null) androidx.compose.material3.FilledIconButton(
                            onClick = { vm.startWorkout(today) }, enabled = today.items.isNotEmpty(), modifier = Modifier.size(72.dp),
                            shapes = IconButtonDefaults.shapes(shape = MaterialShapes.Cookie9Sided.toShape(), pressedShape = MaterialShapes.Cookie4Sided.toShape()),
                        ) { Icon(Icons.Rounded.PlayArrow, "Start ${today.name}", Modifier.size(32.dp)) }
                        else Box(
                            Modifier.size(72.dp).clip(MaterialShapes.Sunny.toShape()).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Timer, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                    }
                    if (today != null) Button(
                        onClick = { vm.startWorkout(today) }, enabled = today.items.isNotEmpty(), shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                    ) { Text("Start workout", style = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)) }
                }
            }
        }
        item {
            OutlinedButton(onClick = { nav.push(Route.Library()) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(8.dp)); Text("Browse exercises")
            }
        }
        item { SectionTitle("Liked routines", action = { TextButton(onClick = { nav.selectTab(Tab.Plans) }) { Text("All routines") } }) }
        if (routines.isEmpty()) item { EmptyNote("No favorite routines") }
        itemsIndexed(routines, key = { _, r -> r.id }) { i, r ->
            GroupedItem(
                i, routines.size,
                supporting = { Text("${r.items.size} exercises") },
                trailing = {
                    FilledTonalButton(onClick = { vm.startWorkout(r) }, enabled = r.items.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Start") }
                },
            ) { Text(r.name, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun ActiveWorkoutView(vm: FormStore, nav: Nav, w: ActiveWorkout) {
    val routine = vm.data.routines.firstOrNull { it.id == w.routineId } ?: return
    val entries = WorkoutLogic.entries(w, routine)
    val target = WorkoutLogic.nextTarget(w, routine)
    val counted = entries.filter { it.item.exerciseId !in w.skipped }
    val doneCount = counted.count { w.complete(it.item.exerciseId) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var finishing by remember { mutableStateOf(false) }
    // Only one card is open: the active exercise, or a finished/skipped one opened to look back at.
    var peek by remember { mutableStateOf<String?>(null) }
    var timerOpen by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    // 4 ticks a second keep countdowns on time (rests don't start on a whole second). Children get `clockNow` and read it
    // themselves, so a tick redraws only the clocks, not this whole screen with every card (it did, even under the fullscreen timer).
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    // Reads the tick (so clocks redraw 4× a second) but returns the real time: right after a state change the last tick
    // is up to 250 ms old, which drew a rest that had just ended as "Rest 0:01" and a just-started set clock below zero.
    val clockNow = { maxOf(now, System.currentTimeMillis()) }
    RestCue(vm, w)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            // Room for the floating toolbar so the last card is never hidden behind it.
            contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(fmtTime(w.elapsedMs(now)), style = MaterialTheme.typography.displaySmallEmphasized, modifier = Modifier.weight(1f))
                        Text("$doneCount/${counted.size}", style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(if (w.paused) "Paused" else "exercises done", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
                    LinearWavyProgressIndicator(
                        progress = eased(if (counted.isEmpty()) 0f else doneCount / counted.size.toFloat()).let { v -> { v } },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
            items(entries, key = { it.item.exerciseId }) { entry ->
                val id = entry.item.exerciseId
                val isTarget = target?.exerciseId == id
                ExerciseCard(
                    vm, nav, w, entry.item, entry.added,
                    open = if (peek != null) peek == id else isTarget, isTarget = isTarget,
                    onToggleOpen = {
                        com.thehhr.form.Haptics.tick(view)
                        // A pending exercise becomes the temporary active one; tapping it again (or finishing or
                        // skipping it) hands the turn back. Finished and skipped cards just open to look back at.
                        if (id in w.skipped) { peek = null; vm.toggleSkip(id) } // tapping a skipped exercise restores it
                        else if (w.complete(id)) peek = if (peek == id) null else id
                        else { peek = null; if (!isTarget || w.jumpTo == id) vm.jumpTo(id) }
                    },
                    modifier = Modifier.animateItem(), covered = timerOpen,
                )
            }
        }
        WorkoutBar(vm, w, clockNow, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            onAdd = { nav.push(Route.Library(Pick.Extra)) }, onFinish = { finishing = true }, onTimer = { timerOpen = true })
    }
    // Logged sets open the finished-workout screen; a session with none just ends.
    fun finish() {
        val summary = vm.finishWorkout()
        if (summary != null && summary.logs.isNotEmpty()) vm.finished = summary else vm.message = "Workout ended. No sets were logged."
    }
    if (timerOpen) FullscreenTimer(vm, nav, w, clockNow, target, onClose = { timerOpen = false }) {
        timerOpen = false
        finish()
    }

    if (finishing) AlertDialog(
        onDismissRequest = { finishing = false },
        icon = { Icon(Icons.Rounded.Flag, null) },
        title = { Text("Finish workout?") },
        text = { Text("Checked sets are saved to your training log. Discard removes every set from this session.") },
        confirmButton = {
            TextButton(onClick = {
                finishing = false
                finish()
            }) { Text("Finish") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { finishing = false; vm.discardWorkout(); vm.message = "Workout discarded" },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Discard") }
                TextButton(onClick = { finishing = false }) { Text("Keep going") }
            }
        },
    )
}

/** Beep + vibrate once when the rest countdown reaches zero. */
@Composable
private fun RestCue(vm: FormStore, w: ActiveWorkout) {
    val rest = w.rest
    val context = LocalContext.current
    LaunchedEffect(rest?.endsAt, rest?.pausedRemaining) {
        if (rest == null || rest.pausedRemaining != null) return@LaunchedEffect
        val wait = rest.endsAt - System.currentTimeMillis()
        if (wait < -5_000) return@LaunchedEffect // ended long ago (app reopened later)
        delay(wait.coerceAtLeast(0))
        // The notification alarm stays quiet while the app is visible, so this is the only cue then.
        if (com.thehhr.form.AppVisibility.visible) com.thehhr.form.Haptics.restEnd(context, vm.data.prefs.restSound)
        // A finished set timer checks its set. Only while visible: in the background the alarm must do it,
        // or completing here would reschedule the alarm and swallow the "Set done" alert.
        if (rest.type == "set" && com.thehhr.form.AppVisibility.visible) vm.completeSetTimer(rest.endsAt)
    }
}

@Composable
private fun ExerciseCard(
    vm: FormStore, nav: Nav, w: ActiveWorkout, item: RoutineItem, added: Boolean,
    open: Boolean, isTarget: Boolean, onToggleOpen: () -> Unit, modifier: Modifier = Modifier, covered: Boolean = false,
) {
    val id = item.exerciseId
    val ex = vm.exercise(id)
    val rows = w.rows(id)
    val skipped = id in w.skipped
    val complete = w.complete(id)
    val units = vm.data.prefs.units
    Card(
        modifier.fillMaxWidth().animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isTarget) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        // Skipped exercises shrink to one dimmed line (tap it, or Restore, to bring it back).
        Row(Modifier.clickable(onClick = onToggleOpen).padding(horizontal = 12.dp, vertical = if (skipped) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // No video while the fullscreen timer covers the list: it decoded and redrew behind it on every frame.
            ExerciseImage(ex, size = if (skipped) 40.dp else 56.dp, animated = open && !skipped && !covered,
                modifier = Modifier.alpha(if (skipped) 0.5f else 1f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(exTitle(ex), style = if (open && !skipped) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleSmall,
                    maxLines = if (skipped) 1 else 2, overflow = TextOverflow.Ellipsis,
                    color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else androidx.compose.ui.graphics.Color.Unspecified)
                val status = when {
                    skipped -> "Skipped"
                    complete -> "Done"
                    else -> "${rows.count { it.done }} of ${rows.size} sets" + if (added) " · added" else ""
                }
                Text(status, style = MaterialTheme.typography.bodySmall,
                    color = if (complete) FormColors.Positive else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // The done badge pops in with the expressive spring (and out again if a set is unchecked).
            AnimatedVisibility(complete,
                enter = androidx.compose.animation.scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) + androidx.compose.animation.fadeOut()) {
                Box(
                    Modifier.size(32.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(FormColors.Positive),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Check, "Done", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.surface) }
            }
            if (skipped) TextButton(onClick = { vm.toggleSkip(id) }) { Text("Restore") }
        }
        AnimatedVisibility(open && !skipped) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetHeader(item, units.weight, units.distance)
                rows.forEachIndexed { i, row -> SetRowView(vm, id, i, row, item, units.weight, units.distance) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { vm.addSet(id) }) { Icon(Icons.Rounded.Add, null); Text("Set") }
                    TextButton(onClick = { vm.removeSet(id) }, enabled = rows.size > 1 && rows.any { !it.done }) { Icon(Icons.Rounded.Remove, null); Text("Set") }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { nav.push(Route.Library(Pick.Replace(id))) }) { Icon(Icons.Rounded.SwapHoriz, "Replace exercise") }
                }
            }
        }
        if (open && !skipped) Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)) {
            // Once a set is logged the exercise has started; skipping would hide logged work.
            TextButton(onClick = { vm.toggleSkip(id) }, enabled = rows.none { it.done }) { Text("Skip") }
            TextButton(onClick = { nav.push(Route.Detail(id)) }) { Text("Details") }
        }
    }
}

@Composable
private fun SetRowView(vm: FormStore, exId: String, index: Int, row: SetRow, item: RoutineItem, wUnit: String, dUnit: String, showCheck: Boolean = true) {
    fun set(r: SetRow) = vm.updateRow(exId, index, r)
    val view = LocalView.current
    val rest = vm.workout?.rest
    val timing = rest?.type == "set" && rest.exerciseId == exId && rest.setIndex == index
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (item.timed) {
            val sec = item.unitOrDefault == "sec"
            StepperField(row.duration, if (sec) "seconds" else "minutes", if (sec) 5.0 else 1.0, 0.0..(if (sec) 3600.0 else 600.0),
                { set(row.copy(duration = it)) }, Modifier.weight(1f), enabled = !timing)
            if (item.distance) StepperField(row.distance, dUnit, if (dUnit == "mi") 0.25 else 0.5, 0.0..500.0, { set(row.copy(distance = it)) }, Modifier.weight(1f))
        } else {
            StepperField(row.reps.toDouble(), "reps", 1.0, 1.0..100.0, { set(row.copy(reps = it.toInt())) }, Modifier.weight(1f))
        }
        if (item.weighted && !(item.timed && item.distance)) {
            StepperField(row.weight ?: 0.0, wUnit, if (wUnit == "lb") 5.0 else 2.5, 0.0..2000.0, { set(row.copy(weight = it)) }, Modifier.weight(1f))
        }
        // One button per set: shows the set number, ▶ to start a timed set's countdown, ✓ once done.
        if (showCheck) FilledIconToggleButton(
            checked = row.done || timing,
            onCheckedChange = {
                when {
                    row.done -> vm.toggleRow(exId, index)
                    timing -> { com.thehhr.form.Haptics.setDone(view); vm.completeSetTimer() }
                    item.timed -> vm.startSetTimer(exId, index)
                    else -> { com.thehhr.form.Haptics.setDone(view); vm.toggleRow(exId, index) }
                }
            },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = Modifier.size(IconButtonDefaults.mediumContainerSize()),
        ) {
            when {
                row.done -> Icon(Icons.Rounded.Check, "Set ${index + 1} done")
                timing -> Icon(Icons.Rounded.Check, "Finish set ${index + 1} now")
                item.timed -> Icon(Icons.Rounded.PlayArrow, "Start timer for set ${index + 1}")
                else -> Text("${index + 1}", style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.semantics { contentDescription = "Mark set ${index + 1} done" })
            }
        }
    }
}

/** Unit labels once per card, aligned over the stepper columns. */
@Composable
private fun SetHeader(item: RoutineItem, wUnit: String, dUnit: String, showCheck: Boolean = true) {
    val labels = buildList {
        if (item.timed) { add(if (item.unitOrDefault == "sec") "sec" else "min"); if (item.distance) add(dUnit) } else add("reps")
        if (item.weighted && !(item.timed && item.distance)) add(wUnit)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        if (showCheck) Spacer(Modifier.width(IconButtonDefaults.mediumContainerSize().width))
    }
}


/** What the workout clock shows right now: a rest / warm-up / set-timer countdown, the up-counting set clock, or the session. */
private class Clock(val label: String, val time: String, val counting: Boolean, val progress: Float?, val kind: String)

private fun clockOf(w: ActiveWorkout, now: Long): Clock {
    val rest = w.rest
    val left = rest?.let { it.pausedRemaining ?: (it.endsAt - now) }
    if (rest != null && left != null && left > 0) {
        val label = when { rest.type == "set" -> "Set ${(rest.setIndex ?: 0) + 1}"; rest.warmup -> "Warm-up"; else -> "Rest" }
        return Clock(label, fmtTime(left + 999), true, (left / (rest.total * 1000f)).coerceIn(0f, 1f), if (rest.type == "set") "set" else "rest")
    }
    // Up-counting set clock: from the end of a finished rest, or from when rest was skipped; a forgotten one stops showing.
    val from = (if (rest != null && rest.type != "set") rest.endsAt else w.setClockFrom)?.takeIf { now - it < 15 * 60_000 && !w.paused }
    if (from != null) return Clock("Set", fmtTime(now - from), false, null, "up")
    return Clock(if (w.paused) "Paused" else "Workout", fmtTime(w.elapsedMs(now)), false, null, "session")
}

/** Active-workout bar: add · pause · finish, then the clock. Tap the clock for the fullscreen timer. */
@Composable
private fun WorkoutBar(vm: FormStore, w: ActiveWorkout, now: () -> Long, modifier: Modifier, onAdd: () -> Unit, onFinish: () -> Unit, onTimer: () -> Unit) {
    val clock = clockOf(w, now())
    // M3 Expressive floating toolbar (vibrant: primary container). It stays out; the clock in it must always show.
    androidx.compose.material3.HorizontalFloatingToolbar(
        expanded = true, modifier = modifier,
        colors = androidx.compose.material3.FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        // The toolbar is 72 dp tall, so the 48 dp clock pill has 12 dp above and below; match that on its right.
        contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
    ) {
        run {
            IconButton(onClick = onAdd) { Icon(Icons.Rounded.Add, "Add exercise") }
            IconButton(onClick = vm::togglePause) {
                Icon(if (w.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (w.paused) "Resume" else "Pause")
            }
            IconButton(onClick = onFinish) { Icon(Icons.Rounded.Flag, "Finish workout") }
            androidx.compose.material3.Surface(
                onClick = onTimer, shape = androidx.compose.foundation.shape.CircleShape,
                color = if (clock.counting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (clock.counting) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                // Fixed width: the bar must not resize as the clock text changes.
                modifier = Modifier.padding(start = 4.dp).width(112.dp).height(48.dp)
                    .semantics { contentDescription = "${clock.label} ${clock.time}. Open fullscreen timer" },
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(clock.label, style = MaterialTheme.typography.labelSmall)
                        // Tabular digits: the text width (and the icon beside it) no longer jumps as the seconds change.
                        Text(clock.time, style = MaterialTheme.typography.titleMediumEmphasized.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}

/** Fullscreen rest / set timer: one big squiggly clock (tap it for the action that matters now), the set you're on, and its controls. */
@Composable
private fun FullscreenTimer(vm: FormStore, nav: Nav, w: ActiveWorkout, now: () -> Long, target: RoutineItem?, onClose: () -> Unit, onFinish: () -> Unit) {
    val clock = clockOf(w, now())
    val view = LocalView.current
    val units = vm.data.prefs.units
    val targetId = target?.exerciseId
    val rows = targetId?.let { w.rows(it) }.orEmpty()
    val restingFor = w.rest?.exerciseId?.takeIf { clock.kind == "set" }
    val pendingIndex = rows.indexOfFirst { !it.done }
    // One action per moment, shared by the circle and the main button.
    val action: Pair<String, () -> Unit>? = when {
        clock.kind == "rest" -> "Skip" to { com.thehhr.form.Haptics.tick(view); vm.skipRest() }
        clock.kind == "set" -> "Finish set" to { com.thehhr.form.Haptics.setDone(view); vm.completeSetTimer() }
        targetId == null -> "Finish workout" to onFinish
        w.paused -> null
        else -> "Log set" to { com.thehhr.form.Haptics.setDone(view); vm.logNextSet() }
    }
    // Countdowns ride the accent; once rest is over the ring turns to the complement so "go" reads at a glance.
    val ringColor by androidx.compose.animation.animateColorAsState(
        if (clock.kind == "up" || targetId == null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        MaterialTheme.motionScheme.fastEffectsSpec(), label = "ring") // fast: repeated taps must not leave the colour behind the text
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxSize().padding(androidx.compose.foundation.layout.WindowInsets.systemBars.asPaddingValues()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(w.routineName, Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    androidx.compose.material3.FilledTonalIconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, "Close timer") }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(280.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .clickable(enabled = action != null, onClickLabel = action?.first) { action?.second?.invoke() },
                    contentAlignment = Alignment.Center,
                ) {
                    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() },
                        cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    // Counting down: glide linearly between the once-a-second ticks. A tap (skip, log, +30s) jumps far: spring there.
                    val target = clock.progress ?: 1f
                    val ring = remember { androidx.compose.animation.core.Animatable(target) }
                    val jump = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
                    val oneSecond = w.rest?.total?.takeIf { it > 0 }?.let { 1f / it } ?: 0f
                    LaunchedEffect(target) {
                        val drop = ring.value - target
                        if (clock.counting && drop > 0f && drop <= oneSecond * 1.5f)
                            ring.animateTo(target, androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing))
                        else ring.animateTo(target, jump)
                    }
                    CircularWavyProgressIndicator(progress = { ring.value }, Modifier.fillMaxSize().padding(6.dp), color = ringColor, stroke = stroke, trackStroke = stroke,
                        wavelength = 48.dp, amplitude = { 1f })
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(clock.label, style = MaterialTheme.typography.titleLargeEmphasized, color = ringColor)
                        Text(clock.time, style = MaterialTheme.typography.displayLargeEmphasized.copy(fontSize = androidx.compose.ui.unit.TextUnit(if (clock.time.length > 5) 52f else 72f, androidx.compose.ui.unit.TextUnitType.Sp), fontFeatureSettings = "tnum"),
                            maxLines = 1, modifier = Modifier.semantics { contentDescription = "${clock.label} ${clock.time}" })
                        action?.let { Text("Tap to ${it.first.lowercase()}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Spacer(Modifier.height(20.dp))
                val exId = restingFor ?: targetId
                val ex = exId?.let { vm.exercise(it) }
                if (ex != null) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (clock.kind == "rest") "Next: ${exTitle(ex)}" else exTitle(ex), style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (restingFor == null && rows.isNotEmpty()) Text("Set ${(rows.count { it.done } + 1).coerceAtMost(rows.size)} of ${rows.size}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // The set you're about to do, editable right here (reps / time, weight, distance).
                    if (target != null && restingFor == null && pendingIndex >= 0) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SetHeader(target, units.weight, units.distance, showCheck = false)
                        SetRowView(vm, target.exerciseId, pendingIndex, rows[pendingIndex], target, units.weight, units.distance, showCheck = false)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val big = Modifier.weight(1f).height(ButtonDefaults.MediumContainerHeight)
                    val bigPad = PaddingValues(horizontal = 16.dp)
                    val bigText = ButtonDefaults.textStyleFor(ButtonDefaults.MediumContainerHeight)
                    // Fixed pair (+30s, Details): the ring is the main action. Only "all done" swaps in Finish workout.
                    val exId = restingFor ?: targetId
                    if (exId == null) Button(onClick = onFinish, shapes = ButtonDefaults.shapes(), modifier = big, contentPadding = bigPad) {
                        Icon(Icons.Rounded.Flag, null); Spacer(Modifier.width(8.dp)); Text("Finish workout", style = bigText)
                    } else {
                        FilledTonalButton(onClick = { com.thehhr.form.Haptics.tick(view); vm.extendRest(30) }, enabled = !w.paused,
                            shapes = ButtonDefaults.shapes(), modifier = big, contentPadding = bigPad) { Text("+30s", style = bigText) }
                        Button(onClick = { onClose(); nav.push(Route.Detail(exId)) }, shapes = ButtonDefaults.shapes(), modifier = big, contentPadding = bigPad) {
                            Text("Details", style = bigText)
                        }
                    }
                }
            }
        }
    }
}
