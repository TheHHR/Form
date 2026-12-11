@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.thehhr.form.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import com.thehhr.form.data.jsTitle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thehhr.form.FormStore
import com.thehhr.form.data.Muscles
import com.thehhr.form.data.ProgressLog
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.jsRound
import java.time.LocalDate
import androidx.compose.runtime.LaunchedEffect
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Week / Month / All, as the web dashboard. Tapping a day (week, month) or a month (all) narrows the
 * stats, muscle heatmap and history to it; tapping it again clears the selection.
 */
@Composable
fun ProgressTab(vm: FormStore, nav: Nav) {
    val logs = vm.data.logs
    if (logs.isEmpty()) {
        CenteredEmpty("No training logged yet", "Finish a workout or log progress from an exercise and it shows up here.")
        return
    }
    // The web config may say "all"; Year replaced it natively.
    var scope by rememberSaveable { mutableStateOf(vm.data.prefs.defaultView.let { if (it == "all") "year" else it }.takeIf { it in listOf("week", "month", "year") } ?: "week") }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var shownDays by rememberSaveable { mutableIntStateOf(14) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) } // "YYYY-MM-DD" or, in Year, "YYYY-MM"
    var allExercises by rememberSaveable { mutableStateOf(false) }
    val weekStart = vm.data.prefs.weekStart
    val today = LocalDate.now()
    val byDate = remember(logs) { logs.groupBy { it.date } }

    val (from, to) = when (scope) {
        "week" -> {
            val back = (today.dayOfWeek.value % 7 - weekStart + 7) % 7
            val s = today.minusDays(back.toLong()).plusWeeks(offset.toLong()); s to s.plusDays(6)
        }
        "month" -> { val m = YearMonth.from(today).plusMonths(offset.toLong()); m.atDay(1) to m.atEndOfMonth() }
        else -> { val y = today.year + offset; LocalDate.of(y, 1, 1) to LocalDate.of(y, 12, 31) }
    }
    // The selection narrows the range everything below reads from.
    val (selFrom, selTo) = when {
        selected == null -> from.toString() to to.toString()
        selected!!.length == 7 -> YearMonth.parse(selected).let { it.atDay(1).toString() to it.atEndOfMonth().toString() }
        else -> selected!! to selected!!
    }
    val rangeLogs = remember(logs, selFrom, selTo) { logs.filter { it.date in selFrom..selTo } }
    // Publish the span on screen so the AI coach's "Selected" option reviews the same days.
    LaunchedEffect(selFrom, selTo) {
        AiSession.progressFrom = LocalDate.parse(selFrom)
        AiSession.progressTo = LocalDate.parse(selTo)
    }
    val sessions = rangeLogs.map { it.date }.distinct().size
    val sets = rangeLogs.sumOf { if (it.timed) it.intervals ?: 0 else it.sets ?: 0 }
    val volume = rangeLogs.sumOf(WorkoutLogic::volume)
    val heat = remember(rangeLogs) { Muscles.heat(rangeLogs, vm::exercise) }
    val dates = byDate.keys.filter { it in selFrom..selTo }.sortedDescending()
    val selLabel = selected?.let { if (it.length == 7) YearMonth.parse(it).atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy")) else displayDate(it) }
    fun select(key: String) { selected = if (selected == key) null else key; shownDays = 14 }

    val periodLabel = when {
        scope == "year" && offset == 0 -> "This year"
        scope == "year" -> "${from.year}"
        scope == "week" && offset == 0 -> "This week"
        scope == "week" -> "${from.format(DateTimeFormatter.ofPattern("MMM d"))} – ${to.format(DateTimeFormatter.ofPattern("MMM d"))}"
        offset == 0 -> "This month"
        from.year == today.year -> from.format(DateTimeFormatter.ofPattern("MMMM"))
        else -> from.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    }
    val trainedDays = rangeLogs.map { it.date }.distinct().size
    val exerciseCount = rangeLogs.map { it.exerciseId }.distinct().size

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp + LocalNavInset.current)) {
        item { ChoiceGroup(listOf("week" to "Week", "month" to "Month", "year" to "Year"), scope, { scope = it; offset = 0; selected = null }, Modifier.padding(vertical = 8.dp)) }
        item {
            // Header like M3 Expressive health apps: period title with its arrows, one big number, a plain-language line.
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // Tap the title to jump back to the current period (plain text: no press effect).
                Text(selLabel ?: periodLabel, Modifier.weight(1f).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null,
                        enabled = offset != 0 || selected != null, onClickLabel = "Go to current $scope") { offset = 0; selected = null },
                    style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1)
                run {
                    FilledTonalIconButton(onClick = { offset--; selected = null }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous $scope")
                    }
                    FilledTonalIconButton(onClick = { offset++; selected = null }, enabled = offset < 0, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next $scope")
                    }
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                // Rolls like every other number in the app (theme springs), not a generic slide.
                RollingText("%,d".format(sets), sets.toDouble(), style = MaterialTheme.typography.displayMediumEmphasized)
                Text(if (sets == 1) " set" else " sets", Modifier.padding(bottom = 10.dp, start = 4.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            }
            Text(
                when {
                    trainedDays == 0 -> "Nothing logged here yet."
                    selected?.length == 10 -> "$exerciseCount exercise${if (exerciseCount == 1) "" else "s"} on this day."
                    else -> "You trained on $trainedDays day${if (trainedDays == 1) "" else "s"}" + if (selected == null && offset == 0) " this $scope." else "."
                },
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Box(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
                // Week bars, month calendar and year bars cross-fade while the card resizes, instead of snapping.
                val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                val size = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntSize>()
                androidx.compose.animation.AnimatedContent(scope, transitionSpec = {
                    (androidx.compose.animation.fadeIn(fade) togetherWith androidx.compose.animation.fadeOut(fade)) using androidx.compose.animation.SizeTransform(clip = false) { _, _ -> size }
                }, label = "chart") { sc ->
                when (sc) {
                    "week" -> {
                        val days = (0..6).map { from.plusDays(it.toLong()) }
                        Bars(days.map { d -> byDate[d.toString()].orEmpty().sumOf(::setCount) },
                            days.map { it.format(DateTimeFormatter.ofPattern("EEEEE")) },
                            days.map { displayDate(it.toString()) }, days.indexOf(today),
                            days.indexOfFirst { it.toString() == selected }) { select(days[it].toString()) }
                    }
                    "month" -> Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(12.dp)) { MonthGrid(YearMonth.from(from), weekStart, byDate.keys, today, selected) { select(it) } }
                    }
                    else -> {
                        val months = (1..12).map { YearMonth.of(from.year, it) }
                        Bars(months.map { m -> logs.filter { it.date.startsWith(m.toString()) }.sumOf(::setCount) },
                            months.map { it.month.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) },
                            months.map { it.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy")) },
                            months.indexOf(YearMonth.from(today)), months.indexOfFirst { it.toString() == selected }) { select(months[it].toString()) }
                    }
                }
                }
            }
        }
        item {
            // Numbers as a segmented list: label left, big value right.
            val rows = listOf(
                (if (sessions == 1) "Session" else "Sessions") to "$sessions",
                "Exercises" to "$exerciseCount",
                "Volume (${vm.data.prefs.units.weight})" to compact(volume),
            )
            Column(Modifier.padding(top = 8.dp)) {
                rows.forEachIndexed { i, (label, value) ->
                    GroupedItem(i, rows.size, trailing = { Text(value, style = MaterialTheme.typography.headlineSmallEmphasized) }) {
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        // An empty range already says "Nothing logged here yet." up top, so Muscles and History are left out
        // instead of repeating it; they animate back in when you move to a range with training.
        if (rangeLogs.isNotEmpty()) item(key = "muscles-title") { SectionTitle("Muscles", Modifier.animateItem()) }
        if (rangeLogs.isNotEmpty()) item(key = "muscles") {
            Card(Modifier.fillMaxWidth().animateItem(), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                if (heat.isEmpty()) EmptyNote("Nothing trained in this range.")
                else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MuscleMap(heat, vm.data.profile.sex, Modifier.height(240.dp))
                    // The web dashboard's breakdown: sets and exercises per body part, with a bar against the busiest.
                    val groups = rangeLogs.groupBy { vm.exercise(it.exerciseId)?.category ?: "other" }
                        .map { (cat, l) -> Triple(cat, l.sumOf(::setCount), l.map { it.exerciseId }.distinct().size) }
                        .sortedByDescending { it.second }
                    val top = groups.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    groups.forEach { (cat, s, ex) ->
                        Column(Modifier.semantics(mergeDescendants = true) {}) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(jsTitle(cat), Modifier.weight(1f), style = MaterialTheme.typography.titleSmallEmphasized)
                                Text("$s set${if (s == 1) "" else "s"} · $ex exercise${if (ex == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(progress = eased(s / top.toFloat()).let { v -> { v } }, Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp),
                                gapSize = 0.dp, drawStopIndicator = {})
                        }
                    }
                }
            }
        }
        // Per exercise: its best in this range, and the change from the last session before it. Tap for the full trend.
        if (rangeLogs.isNotEmpty()) {
            val units = vm.data.prefs.units
            val exercises = rangeLogs.groupBy { it.exerciseId }.entries.sortedByDescending { (_, l) -> l.sumOf(::setCount) }
            val shown = if (allExercises) exercises else exercises.take(5)
            item(key = "exercises-title") { SectionTitle("Exercises", Modifier.animateItem()) }
            itemsIndexed(shown, key = { _, e -> "ex-${e.key}" }) { i, (id, l) ->
                val t = remember(logs, id, units) { WorkoutLogic.trend(logs, id, units) }
                val best = t?.points?.filter { it.first in selFrom..selTo }?.maxOfOrNull { it.second }
                val before = t?.points?.lastOrNull { it.first < selFrom }?.second
                val unit = t?.unit.orEmpty()
                val n = l.sumOf(::setCount)
                GroupedItem(
                    i, shown.size, modifier = Modifier.animateItem(), onClick = { nav.push(Route.Detail(id)) },
                    leading = { ExerciseImage(vm.exercise(id), size = 56.dp) },
                    supporting = { Text("$n set${if (n == 1) "" else "s"}" + if (best != null) " · best ${num(best)} $unit" else "") },
                    trailing = if (best != null && before != null) ({ ChangeChip(best - before, unit) }) else null,
                ) { Text(exTitle(vm.exercise(id)), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            }
            if (exercises.size > 5) item(key = "exercises-more") {
                TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { allExercises = !allExercises }, modifier = Modifier.fillMaxWidth().animateItem()) {
                    Text(if (allExercises) "Show fewer" else "All ${exercises.size} exercises")
                }
            }
        }
        if (dates.isNotEmpty()) item(key = "history-title") { SectionTitle("History", Modifier.animateItem()) }
        dates.take(shownDays).forEach { date ->
            item(key = "d-$date") {
                Text(displayDate(date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.animateItem().padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
            }
            val dayLogs = byDate[date].orEmpty().sortedBy(ProgressLog::createdAt)
            itemsIndexed(dayLogs, key = { _, l -> l.id }) { i, log ->
                Box(Modifier.animateItem()) { LogRow(vm, log, i, dayLogs.size) { nav.push(Route.Detail(log.exerciseId)) } }
            }
        }
        if (dates.size > shownDays) item { TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = { shownDays += 14 }, modifier = Modifier.fillMaxWidth()) { Text("Show more") } }
    }
}

/** One exercise's progress (Exercise detail): latest value, change since the first point, and a line through each training day. */
@Composable
fun TrendCard(t: WorkoutLogic.Trend, modifier: Modifier = Modifier, lowerIsBetter: Boolean = false, goal: Double? = null, note: String? = null) {
    val pts = t.points.takeLast(60)
    val first = pts.first(); val last = pts.last()
    Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.label, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.Bottom) {
                        RollingText(num(last.second), last.second, style = MaterialTheme.typography.headlineSmallEmphasized)
                        Text(" ${t.unit}", style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(bottom = 2.dp))
                    }
                }
                ChangeChip(last.second - first.second, t.unit, lowerIsBetter)
            }
            TrendLine(pts.map { it.second }, goal, Modifier.fillMaxWidth().height(120.dp)
                .semantics { contentDescription = "${t.label}: ${num(first.second)} on ${displayDate(first.first)}, ${num(last.second)} ${t.unit} on ${displayDate(last.first)}" })
            Row {
                Text(displayDate(first.first), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(displayDate(last.first), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** "+5 kg" on the tertiary container for a change in the good direction (up, or down when [lowerIsBetter]); else neutral. */
@Composable
fun ChangeChip(change: Double, unit: String, lowerIsBetter: Boolean = false) {
    val up = num(change) != "0" && (if (lowerIsBetter) change < 0 else change > 0)
    androidx.compose.material3.Surface(shape = CircleShape,
        color = if (up) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (up) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) {
        Text(when { num(change) == "0" -> "No change"; change > 0 -> "+${num(change)} $unit"; else -> "−${num(-change)} $unit" },
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLargeEmphasized)
    }
}

/**
 * The trend line: draws in from the left once (slow effects spec, no overshoot), with a soft fill and the latest point
 * marked. A [goal] is a dashed line, and the scale stretches to include it.
 */
@Composable
private fun TrendLine(values: List<Double>, goal: Double?, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val goalColor = MaterialTheme.colorScheme.tertiary
    val reveal = remember(values) { androidx.compose.animation.core.Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(values) { reveal.animateTo(1f, spec) }
    Canvas(modifier) {
        val lo = minOf(values.min(), goal ?: values.min()); val hi = maxOf(values.max(), goal ?: values.max())
        val r = 4.dp.toPx()
        val pts = values.mapIndexed { i, v ->
            val y = if (hi == lo) size.height / 2 else r + (size.height - 2 * r) * (1 - ((v - lo) / (hi - lo)).toFloat())
            androidx.compose.ui.geometry.Offset(r + (size.width - 2 * r) * i / (values.size - 1).coerceAtLeast(1), y)
        }
        val line = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
        val fill = androidx.compose.ui.graphics.Path().apply {
            addPath(line); lineTo(pts.last().x, size.height); lineTo(pts.first().x, size.height); close()
        }
        clipRect(right = size.width * reveal.value) {
            drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color.copy(alpha = 0.2f), color.copy(alpha = 0f))))
            drawPath(line, color, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawCircle(color, r * 1.5f, pts.last())
        }
        if (goal != null && hi > lo) {
            val y = r + (size.height - 2 * r) * (1 - ((goal - lo) / (hi - lo)).toFloat())
            drawLine(goalColor, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1.5.dp.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
    }
}

/** Full-height centered message for tabs with nothing to show yet. */
@Composable
fun CenteredEmpty(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Insights, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StatValue(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineMediumEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

fun compact(v: Double) = if (v >= 10_000) "${jsRound(v / 100) / 10.0}k".replace(".0k", "k") else "${jsRound(v)}"

/** Sets in a log: intervals for timed logs. */
fun setCount(l: ProgressLog) = if (l.timed) l.intervals ?: 0 else l.sets ?: 0

/**
 * Tappable pill bars (no track) with a right-hand scale. The selected column turns the complement colour with a
 * cookie badge just above it; today's label takes the accent. Pressing a bar squeezes it and squares its corners
 * (the M3 Expressive press morph). Empty columns are dots and can't be selected.
 */
@Composable
private fun Bars(values: List<Int>, labels: List<String>, names: List<String>, today: Int, selected: Int, onTap: (Int) -> Unit) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val bar = MaterialTheme.colorScheme.primary
    val pick = MaterialTheme.colorScheme.tertiary
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val guide = MaterialTheme.colorScheme.outlineVariant
    val chart = 168.dp
    val head = 12.dp // breathing room above the tallest bar
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            // Guide line at the top value.
            Canvas(Modifier.fillMaxWidth().padding(top = head).height(1.dp)) {
                drawLine(guide, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
            }
            Row(Modifier.fillMaxWidth()) {
                values.forEachIndexed { i, v ->
                    val isSel = i == selected
                    val enabled = v > 0
                    // Read in the layout step only (not composition), so a period change re-lays the bars without recomposing them.
                    val h = androidx.compose.animation.core.animateFloatAsState(v / max.toFloat(), MaterialTheme.motionScheme.fastSpatialSpec(), label = "bar")
                    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val corner by androidx.compose.animation.core.animateIntAsState(if (pressed) 30 else 50, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
                    val squeeze by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.9f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "squeeze")
                    val color by androidx.compose.animation.animateColorAsState(if (!enabled) empty else if (isSel) pick else bar,
                        MaterialTheme.motionScheme.fastEffectsSpec(), label = "barColor")
                    Column(
                        Modifier.weight(1f).clickable(interaction, indication = null, enabled = enabled, onClickLabel = "Select") { onTap(i) }
                            .semantics { contentDescription = "${names[i]}, $v sets"; this.selected = isSel },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(Modifier.fillMaxWidth().height(chart + head), verticalArrangement = Arrangement.Bottom,
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth(0.72f)
                                    // At least as tall as wide, so an empty or tiny value is a dot, not a sliver.
                                    .layout { m, c ->
                                        val w = c.maxWidth
                                        // Never shorter than wide; a bar going to zero shrinks to the dot instead of snapping.
                                        val bh = maxOf((chart.toPx() * h.value).toInt(), w)
                                        val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, bh))
                                        layout(w, bh) { p.place(0, 0) }
                                    }
                                    .graphicsLayer { scaleX = squeeze; scaleY = squeeze; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(corner))
                                    .background(color),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                // The selection badge sits inside the bar's rounded top, scaled to the bar's width.
                                androidx.compose.animation.AnimatedVisibility(isSel && enabled, enter = popIn(), exit = popOut()) {
                                    Box(Modifier.padding(top = 3.dp).widthIn(max = 28.dp).fillMaxWidth(0.84f).aspectRatio(1f)
                                        .clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.onTertiary),
                                        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.fillMaxSize(0.62f), tint = pick) }
                                }
                            }

                        }
                        Text(labels[i], Modifier.padding(top = 8.dp),
                            style = if (isSel || i == today) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                            color = when { isSel -> pick; i == today -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                    }
                }
            }
        }
        // Scale: each label is centred on its line, the top on the dashed guide, 0 on the baseline.
        Column(Modifier.padding(start = 6.dp, top = head - 8.dp).height(chart + 16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text("$max", Modifier.height(16.dp), style = MaterialTheme.typography.labelMediumEmphasized)
            if (max >= 4) Text("${max / 2}", Modifier.height(16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("0", Modifier.height(16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Calendar for one month; days with logs are filled, tap a day to select it. */
@Composable
private fun MonthGrid(month: YearMonth, weekStart: Int, logged: Set<String>, today: LocalDate, selected: String?, onDay: (String) -> Unit) {
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value % 7 - weekStart + 7) % 7
    val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Row(Modifier.fillMaxWidth()) {
        (0..6).forEach { i ->
            val d = java.time.DayOfWeek.of(((weekStart + i + 6) % 7) + 1)
            Text(d.name.take(1), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            (0..6).forEach { i ->
                val day = week.getOrNull(i)
                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                    if (day != null) {
                        val key = day.toString()
                        val has = key in logged
                        val sel = key == selected
                        // The picked day morphs into a cookie and fades to the accent, like the picked bar's badge.
                        val shape by androidx.compose.animation.core.animateFloatAsState(if (sel) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "dayShape")
                        val fill by androidx.compose.animation.animateColorAsState(
                            when { sel -> MaterialTheme.colorScheme.primary; has -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.surface.copy(alpha = 0f) },
                            MaterialTheme.motionScheme.fastEffectsSpec(), label = "dayFill")
                        Box(
                            Modifier.size(36.dp).clip(MorphShape(CircleToCookie, shape))
                                .then(if (day == today && !sel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                .background(fill)
                                .clickable(enabled = has) { onDay(key) }
                                .semantics { contentDescription = displayDate(key) + if (has) ", trained" else "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${day.dayOfMonth}", style = MaterialTheme.typography.labelLarge,
                                color = when { sel -> MaterialTheme.colorScheme.onPrimary; has -> MaterialTheme.colorScheme.primary
                                    day == today -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                                fontWeight = if (day == today) androidx.compose.ui.text.font.FontWeight.Bold else null)
                        }
                    }
                }
            }
        }
    }
}
