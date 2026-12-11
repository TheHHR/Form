package com.thehhr.form

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ColorFilter
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.thehhr.form.data.DayLog
import com.thehhr.form.data.Fuel
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.data.jsNum
import com.thehhr.form.data.jsRound
import com.thehhr.form.data.today
import com.thehhr.form.ui.Accents
import com.thehhr.form.ui.Complement
import com.thehhr.form.ui.darkScheme
import com.thehhr.form.ui.exTitle
import com.thehhr.form.ui.lightScheme
import kotlinx.coroutines.Job
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.time.LocalDate

/** What the widget shows; read once per render from the store. */
private data class WidgetData(
    val accent: String,
    val training: Boolean,
    val title: String,
    val subtitle: String,
    val canStart: Boolean,
    val kcal: Double, val kcalTarget: Double,
    val protein: Double, val proteinTarget: Double,
    val water: Double, val waterTarget: Double,
    val weekSessions: Int, val weekSets: Int,
    /** Sets per day of this week, first day = the week-start preference; [today] indexes it. */
    val week: List<Int>, val today: Int, val dayLetters: List<String>,
    val routines: List<Pair<String, String>>,
    /** Training: what is running ("Rest", "Warm-up", "Set timer", "Training", "Paused") and its clock (null when paused). */
    val status: String = "Today",
    val clock: Clock? = null,
    val exDone: Int = 0, val exTotal: Int = 0,
    /** Not training: the next scheduled routine after today ("Tomorrow · Legs"). */
    val next: String? = null,
    /** Activity on Fuel: kcal burned (Health Connect plus Form's workouts) and steps; null when off or nothing to show. */
    val burned: Double? = null, val steps: Long? = null,
    /** Today's health: scheduled doses still to take (null: none scheduled) and habits done of all. */
    val dosesLeft: Int? = null, val habitsDone: Int = 0, val habitsTotal: Int = 0,
)

/** A ticking clock: counts down to [at] (rest) or up from it (workout time), both epoch ms. */
private data class Clock(val at: Long, val countDown: Boolean)

/** Responsive "Today" widget: small = today + calories, medium adds protein and water, large adds the week (and routines when tall). */
class FormGlance : GlanceAppWidget() {
    // Exact: LocalSize is the real size (Responsive reports its bucket), so the ring, bars and line counts can fit it.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = FormStore.get(context)
        store.whenReady { } // wait for the vault once; after that the content reads live store state
        provideContent {
            // Health Connect is read after the first frame, never holding it up; that frame uses today's last good read.
            var activity by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(if (store.device.healthEnabled) HealthSync.cached(context) else null) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                if (store.device.healthEnabled) kotlinx.coroutines.withTimeoutOrNull(10_000) {
                    HealthSync.activity(context, LocalDate.now(), store.sessionsToday().mapNotNull { s -> s.start?.let { it to s.end!! } })
                }?.let { activity = it }
            }
            // Read inside the composition so store changes recompose the widget while its session stays open
            // (a value captured outside it went stale: the current exercise didn't follow skips).
            val data = if (store.status == Status.Ready) store.snapshot(activity) else null
            val accent = data?.accent ?: FormStore.get(context).device.lastAccent
            val (p, onP) = Accents[accent] ?: Accents.getValue("blue")
            val t = Accents.getValue(Complement[accent] ?: "cyan").first
            // Follows the app's theme, like FormTheme: its accent (or wallpaper colours when the app uses them, Android 12+)
            // and its Light / Dark / System choice. System leaves light vs dark to the launcher's night mode.
            val wallpaper = store.dynamicColor && android.os.Build.VERSION.SDK_INT >= 31
            val light = if (wallpaper) androidx.compose.material3.dynamicLightColorScheme(context) else lightScheme(p, t)
            val dark = if (wallpaper) androidx.compose.material3.dynamicDarkColorScheme(context) else darkScheme(p, onP, t)
            val colors = when (store.themeMode) {
                "light" -> ColorProviders(scheme = light)
                "dark" -> ColorProviders(scheme = dark)
                else -> ColorProviders(light = light, dark = dark)
            }
            GlanceTheme(colors) { WidgetContent(context, data) }
        }
    }

    /** Picker preview (Android 15+): sample numbers, real layout. */
    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val sample = WidgetData("blue", false, "Push day", "6 exercises", true, 1240.0, 2100.0, 96.0, 140.0, 1500.0, 2500.0, 3, 54,
            listOf(18, 0, 21, 0, 15, 0, 0), 4, listOf("M", "T", "W", "T", "F", "S", "S"),
            listOf("a" to "Push day", "b" to "Pull day", "c" to "Legs"))
        provideContent { GlanceTheme { WidgetContent(context, sample) } }
    }

    private fun FormStore.sessionsToday() = WorkoutLogic.daySessions(data, today(), Fuel.weightKg(data.profile, data.prefs.units))

    private fun FormStore.snapshot(activity: HealthSync.Activity?): WidgetData {
        val d = data
        val day = d.history[today()] ?: DayLog()
        val t = Fuel.effective(d.profile, d.prefs.units)
        val w = workout
        val routine = todaysRoutine()
        val now = LocalDate.now()
        val back = (now.dayOfWeek.value % 7 - d.prefs.weekStart + 7) % 7
        val from = now.minusDays(back.toLong())
        val weekFrom = from.toString()
        val week = d.logs.filter { it.date >= weekFrom && it.date <= now.toString() }
        val days = (0..6).map { from.plusDays(it.toLong()) }
        val title: String; val subtitle: String
        var status = "Today"; var clock: Clock? = null; var exDone = 0; var exTotal = 0; var nextUp: String? = null
        if (w != null) {
            val r = d.routines.firstOrNull { it.id == w.routineId }
            val next = r?.let { WorkoutLogic.nextTarget(w, it) }
            val entries = r?.let { WorkoutLogic.entries(w, it).map { e -> e.item }.filter { e -> e.exerciseId !in w.skipped } }.orEmpty()
            exDone = entries.count { w.complete(it.exerciseId) }; exTotal = entries.size
            val ms = System.currentTimeMillis()
            val rest = w.rest?.takeIf { it.pausedRemaining == null && !w.paused && it.endsAt > ms }
            status = when { w.paused -> "Paused"; rest?.type == "set" -> "Set timer"; rest?.warmup == true -> "Warm-up"; rest != null -> "Rest"; else -> "Training" }
            clock = when { w.paused -> null; rest != null -> Clock(rest.endsAt, true); else -> Clock(ms - w.elapsedMs(ms), false) }
            title = w.routineName
            subtitle = next?.let { n ->
                val rows = w.rows(n.exerciseId)
                "${exTitle(exercise(n.exerciseId))} · set ${(rows.count { it.done } + 1).coerceAtMost(rows.size)} of ${rows.size}"
            } ?: "All done · tap to finish"
        } else {
            title = routine?.name ?: "Rest day"
            subtitle = routine?.let { "${it.items.size} exercises" } ?: "Nothing scheduled"
            nextUp = (1..7).firstNotNullOfOrNull { k ->
                val day = now.plusDays(k.toLong())
                d.schedule[day.dayOfWeek.value % 7]?.let { id -> d.routines.firstOrNull { it.id == id } }?.let { r ->
                    (if (k == 1) "Tomorrow" else day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())) + " · " + r.name
                }
            }
        }
        val sessions = sessionsToday()
        // A burn entered by hand for today (Health page) wins, like steps.
        val burned = d.health.manual[LocalDate.now().toString()]?.kcalBurned?.toDouble()
            ?: if (device.healthEnabled && (activity != null || sessions.isNotEmpty())) HealthSync.burned(sessions, activity).first else null
        return WidgetData(
            accent = d.prefs.accent, training = w != null, title = title, subtitle = subtitle,
            canStart = w == null && routine != null && routine.items.isNotEmpty(),
            kcal = day.meals.sumOf { it.cals }, kcalTarget = t.cals, protein = day.meals.sumOf { it.p }, proteinTarget = t.p,
            water = day.water, waterTarget = t.water,
            weekSessions = week.map { it.date }.distinct().size,
            weekSets = week.sumOf(::sets),
            week = days.map { day -> week.filter { it.date == day.toString() }.sumOf(::sets) }, today = back,
            dayLetters = days.map { it.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) },
            routines = d.routines.filter { it.items.isNotEmpty() }.take(3).map { it.id to it.name },
            status = status, clock = clock, exDone = exDone, exTotal = exTotal, next = nextUp,
            // Steps entered by hand for today win over Health Connect's (and show without it).
            burned = burned, steps = d.health.manual[LocalDate.now().toString()]?.steps?.toLong() ?: activity?.steps?.takeIf { device.healthEnabled },
            // Counts, not "next dose at 20:00": a count stays right until something changes, and every change updates the widget.
            dosesLeft = com.thehhr.form.data.HealthLogic.dosesOn(d.health.medications, d.health.doses, LocalDate.now().toString())
                .takeIf { it.isNotEmpty() }?.count { it.log == null },
            habitsDone = d.health.habitDays[LocalDate.now().toString()].orEmpty().count { id -> d.health.habits.any { it.id == id } },
            habitsTotal = d.health.habits.size,
        )
    }

    private fun sets(l: com.thehhr.form.data.ProgressLog) = if (l.timed) l.intervals ?: 0 else l.sets ?: 0
}

private fun open(ctx: Context, action: String? = null, routineId: String? = null) = actionStartActivity(
    LinkActivity.intent(ctx, action)
        .apply { routineId?.let { putExtra(MainActivity.EXTRA_ROUTINE, it) } },
)

@Composable
private fun WidgetContent(ctx: Context, d: WidgetData?) {
    val c = GlanceTheme.colors
    val size = LocalSize.current
    // Neutral surface like the app's screens; the accent goes on the ring, bars and the play button.
    Scaffold(backgroundColor = c.surface, modifier = GlanceModifier.clickable(open(ctx, MainActivity.ACTION_OPEN_WORKOUT)),
        horizontalPadding = 16.dp) {
        if (d == null) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Open Form to choose your folder", style = TextStyle(color = c.onSurface, fontSize = 14.sp))
            }
            return@Scaffold
        }
        Column(GlanceModifier.fillMaxSize().padding(vertical = 16.dp)) {
            when {
                size.width < 250.dp -> {
                    Workout(ctx, d, titleSize = 17, titleLines = if (size.height < 150.dp) 1 else 2, button = 40.dp, subtitle = size.height >= 170.dp)
                    Spacer(GlanceModifier.defaultWeight())
                    Row(GlanceModifier.clickable(open(ctx, MainActivity.ACTION_LOG_FOOD)), verticalAlignment = Alignment.CenterVertically) {
                        Ring(ctx, d, 44.dp, label = false)
                        Spacer(GlanceModifier.width(10.dp))
                        Calories(d)
                    }
                }
                size.height < 260.dp -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    // The extras (burn under the ring, the live line) only where they fit, so nothing overlaps on short cells.
                    val roomy = size.height >= 160.dp
                    val burn = roomy && d.burned != null
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Ring(ctx, d, (size.height - 40.dp - (if (burn) 36.dp else 0.dp)).coerceIn(64.dp, 104.dp), label = true,
                            modifier = GlanceModifier.clickable(open(ctx, MainActivity.ACTION_LOG_FOOD)))
                        if (burn) { Spacer(GlanceModifier.height(6.dp)); Burn(d) }
                    }
                    Spacer(GlanceModifier.width(16.dp))
                    Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                        Workout(ctx, d, titleSize = 18, titleLines = 1, button = 40.dp)
                        Spacer(GlanceModifier.defaultWeight())
                        if (roomy && hasLive(d)) { Live(d); Spacer(GlanceModifier.height(10.dp)) }
                        Macros(ctx, d)
                    }
                }
                else -> {
                    Workout(ctx, d, titleSize = 22, titleLines = 2, button = 48.dp)
                    Spacer(GlanceModifier.height(16.dp))
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Ring(ctx, d, 96.dp, label = true, modifier = GlanceModifier.clickable(open(ctx, MainActivity.ACTION_LOG_FOOD)))
                        Spacer(GlanceModifier.width(16.dp))
                        Column(GlanceModifier.defaultWeight()) { Macros(ctx, d, stacked = true) }
                    }
                    if (hasHealth(d)) { Spacer(GlanceModifier.height(12.dp)); HealthLine(ctx, d) }
                    Spacer(GlanceModifier.defaultWeight())
                    // Bars take what height is left (fixed parts above are about 220 dp), within reason.
                    Week(d, barMax = (size.height - (if (size.height >= 420.dp) 380.dp else 250.dp)).coerceIn(24.dp, 64.dp))
                    if (size.height >= 420.dp) Routines(ctx, d)
                }
            }
        }
    }
}

/** "Today" / "Training now", the routine and what's next, with a cookie-shaped play (or open) button. */
@Composable
private fun Workout(ctx: Context, d: WidgetData, titleSize: Int, titleLines: Int, button: Dp, subtitle: Boolean = true) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (d.training) d.status else "Today", style = TextStyle(color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium))
                d.clock?.let { Spacer(GlanceModifier.width(6.dp)); LiveClock(ctx, it) }
            }
            Text(d.title, style = TextStyle(color = c.onSurface, fontSize = titleSize.sp, fontWeight = FontWeight.Bold), maxLines = titleLines)
            if (subtitle) Text(d.subtitle, style = TextStyle(color = c.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
        }
        if (d.training || d.canStart) {
            Spacer(GlanceModifier.width(8.dp))
            val label = if (d.training) "Open workout" else "Start ${d.title}"
            Box(GlanceModifier.size(button).clickable(open(ctx, if (d.training) MainActivity.ACTION_OPEN_WORKOUT else MainActivity.ACTION_START_TODAY))
                .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Image(ImageProvider(Art.cookie(ctx, button)), null, GlanceModifier.size(button), colorFilter = ColorFilter.tint(c.primary))
                Image(ImageProvider(if (d.training) R.drawable.ic_widget_timer else R.drawable.ic_widget_play), null,
                    GlanceModifier.size(button * 0.5f), colorFilter = ColorFilter.tint(c.onPrimary))
            }
        }
    }
}

/** Calories as a wavy ring (red once over target), optionally with what's left in the middle. */
@Composable
private fun Ring(ctx: Context, d: WidgetData, size: Dp, label: Boolean, modifier: GlanceModifier = GlanceModifier) {
    val c = GlanceTheme.colors
    val over = d.kcal > d.kcalTarget
    val left = jsRound(kotlin.math.abs(d.kcalTarget - d.kcal))
    Box(modifier.size(size).semantics { contentDescription = "${left} kcal ${if (over) "over" else "left"}. Log food" }, contentAlignment = Alignment.Center) {
        Image(ImageProvider(Art.ring(ctx, size, (d.kcal / d.kcalTarget.coerceAtLeast(1.0)).toFloat())), null, GlanceModifier.size(size),
            colorFilter = ColorFilter.tint(if (over) c.error else c.primary))
        if (label) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%,d".format(left), style = TextStyle(color = c.onSurface, fontSize = (if (size < 88.dp) 16 else 20).sp, fontWeight = FontWeight.Bold))
            Text(if (over) "kcal over" else "kcal left", style = TextStyle(color = if (over) c.error else c.onSurfaceVariant, fontSize = 11.sp))
        }
    }
}

/** Small widget: the number beside the ring. */
@Composable
private fun Calories(d: WidgetData) {
    val c = GlanceTheme.colors
    val over = d.kcal > d.kcalTarget
    Column {
        Text("%,d".format(jsRound(kotlin.math.abs(d.kcalTarget - d.kcal))), style = TextStyle(color = c.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
        Text(if (over) "kcal over" else "kcal left", style = TextStyle(color = if (over) c.error else c.onSurfaceVariant, fontSize = 11.sp))
    }
}

/** Protein and water bars, side by side or stacked; tapping opens Log food. */
@Composable
private fun Macros(ctx: Context, d: WidgetData, stacked: Boolean = false) {
    val protein = @Composable { m: GlanceModifier ->
        Meter("Protein", "${jsRound(d.protein)}", " / ${jsRound(d.proteinTarget)} g", d.protein / d.proteinTarget.coerceAtLeast(1.0), m) {
            QuickButton(ctx, R.drawable.ic_widget_add, "Log meal", open(ctx, MainActivity.ACTION_LOG_FOOD))
        }
    }
    val water = @Composable { m: GlanceModifier ->
        Meter("Water", liters(d.water), " / ${liters(d.waterTarget)} L", d.water / d.waterTarget.coerceAtLeast(1.0), m) {
            QuickButton(ctx, R.drawable.ic_water, "Add 250 ml water", androidx.glance.appwidget.action.actionRunCallback<AddWaterAction>())
        }
    }
    if (stacked) Column(GlanceModifier.fillMaxWidth().clickable(open(ctx, MainActivity.ACTION_LOG_FOOD))) {
        protein(GlanceModifier.fillMaxWidth()); Spacer(GlanceModifier.height(12.dp)); water(GlanceModifier.fillMaxWidth())
    } else Row(GlanceModifier.fillMaxWidth().clickable(open(ctx, MainActivity.ACTION_LOG_FOOD))) {
        protein(GlanceModifier.defaultWeight()); Spacer(GlanceModifier.width(12.dp)); water(GlanceModifier.defaultWeight())
    }
}

private fun liters(ml: Double) = jsNum(jsRound(ml / 100) / 10.0)

@Composable
private fun Meter(label: String, value: String, rest: String, fraction: Double, modifier: GlanceModifier, button: @Composable () -> Unit) {
    val c = GlanceTheme.colors
    Column(modifier) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(GlanceModifier.defaultWeight()) {
                Text(label, style = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(value, style = TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(rest, style = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.width(6.dp))
            button()
        }
        Spacer(GlanceModifier.height(6.dp))
        LinearProgressIndicator(fraction.toFloat().coerceIn(0f, 1f), GlanceModifier.fillMaxWidth().height(6.dp).cornerRadius(3.dp),
            color = c.primary, backgroundColor = c.secondaryContainer)
    }
}

/** Small tonal cookie button on a meter: log a meal, or add 250 ml of water in place. */
@Composable
private fun QuickButton(ctx: Context, icon: Int, label: String, action: androidx.glance.action.Action) {
    val c = GlanceTheme.colors
    Box(GlanceModifier.size(32.dp).clickable(action).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Image(ImageProvider(Art.cookie(ctx, 32.dp)), null, GlanceModifier.size(32.dp), colorFilter = ColorFilter.tint(c.secondaryContainer))
        Image(ImageProvider(icon), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(c.onSecondaryContainer))
    }
}

/** Ticking rest countdown or workout time beside the status (Glance has no clock, so a RemoteViews Chronometer). */
@Composable
private fun LiveClock(ctx: Context, clock: Clock) {
    val color = GlanceTheme.colors.primary.getColor(ctx).toArgb()
    val views = android.widget.RemoteViews(ctx.packageName, R.layout.widget_clock).apply {
        setChronometer(R.id.clock, android.os.SystemClock.elapsedRealtime() + (clock.at - System.currentTimeMillis()), null, true)
        setChronometerCountDown(R.id.clock, clock.countDown)
        setTextColor(R.id.clock, color)
    }
    androidx.glance.appwidget.AndroidRemoteViews(views)
}

private fun hasLive(d: WidgetData) = if (d.training) d.exTotal > 0 else d.next != null

private fun hasHealth(d: WidgetData) = d.dosesLeft != null || d.habitsTotal > 0

/** Today's doses still to take and habits done; tapping opens the Health page. */
@Composable
private fun HealthLine(ctx: Context, d: WidgetData) {
    val c = GlanceTheme.colors
    val parts = listOfNotNull(
        d.dosesLeft?.let { if (it == 0) "All doses taken" else "$it dose${if (it == 1) "" else "s"} to take" },
        d.habitsTotal.takeIf { it > 0 }?.let { "Habits ${d.habitsDone}/$it" },
    )
    Text(parts.joinToString(" · "), GlanceModifier.fillMaxWidth().clickable(open(ctx, MainActivity.ACTION_OPEN_HEALTH)),
        style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
}

/** Training: exercises done as a bar. Otherwise the next scheduled routine. */
@Composable
private fun Live(d: WidgetData) {
    val c = GlanceTheme.colors
    if (d.training) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(d.exDone / d.exTotal.coerceAtLeast(1).toFloat(), GlanceModifier.defaultWeight().height(4.dp).cornerRadius(2.dp),
            color = c.primary, backgroundColor = c.secondaryContainer)
        Spacer(GlanceModifier.width(8.dp))
        Text("${d.exDone}/${d.exTotal} exercises", style = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
    } else Text("Next: ${d.next}", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
}

/** Under the ring: the day's burn and steps (Activity on Fuel). */
@Composable
private fun Burn(d: WidgetData) {
    val c = GlanceTheme.colors
    Column(GlanceModifier.semantics { contentDescription = "${jsRound(d.burned ?: 0.0)} kcal burned" + (d.steps?.let { ", $it steps" } ?: "") },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("%,d burned".format(jsRound(d.burned ?: 0.0)), style = TextStyle(color = c.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        d.steps?.let { Text("%,d steps".format(it), style = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp), maxLines = 1) }
    }
}

/** This week's sets per day as pill bars; today's day letter in the accent. */
@Composable
private fun Week(d: WidgetData, barMax: Dp) {
    val c = GlanceTheme.colors
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text("This week", GlanceModifier.defaultWeight(), style = TextStyle(color = c.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium))
        Text("${d.weekSessions} session${if (d.weekSessions == 1) "" else "s"} · ${d.weekSets} sets", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp))
    }
    Spacer(GlanceModifier.height(8.dp))
    val top = d.week.maxOrNull()?.coerceAtLeast(1) ?: 1
    Row(GlanceModifier.fillMaxWidth()) {
        d.week.forEachIndexed { i, n ->
            Column(GlanceModifier.defaultWeight().height(barMax + 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.Bottom) {
                val h = if (n == 0) 6.dp else (barMax * (n / top.toFloat())).coerceAtLeast(10.dp)
                Box(GlanceModifier.width(12.dp).height(h).cornerRadius(6.dp).background(if (n == 0) c.secondaryContainer else c.primary)) {}
                Spacer(GlanceModifier.height(4.dp))
                Text(d.dayLetters[i], style = TextStyle(color = if (i == d.today) c.primary else c.onSurfaceVariant, fontSize = 11.sp,
                    fontWeight = if (i == d.today) FontWeight.Bold else FontWeight.Normal))
            }
        }
    }
}

/** Tall widget: quick-start rows for the first routines. */
@Composable
private fun Routines(ctx: Context, d: WidgetData) {
    val c = GlanceTheme.colors
    Spacer(GlanceModifier.height(12.dp))
    d.routines.forEach { (id, name) ->
        Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp).background(c.surfaceVariant).cornerRadius(16.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(open(ctx, if (d.training) MainActivity.ACTION_OPEN_WORKOUT else MainActivity.ACTION_START_ROUTINE, id))
            .semantics { contentDescription = if (d.training) "Open workout" else "Start $name" },
            verticalAlignment = Alignment.CenterVertically) {
            Text(name, GlanceModifier.defaultWeight(), style = TextStyle(color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            if (!d.training) Image(ImageProvider(R.drawable.ic_widget_play), null, GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(c.primary))
        }
    }
}

/**
 * Shapes Glance can't draw: white alpha-only bitmaps the widget tints with theme colours, so they follow light/dark like
 * everything else. Alpha-only keeps them small (RemoteViews carry every bitmap of every size bucket through one binder call).
 */
private object Art {
    private fun canvas(ctx: Context, size: Dp): Pair<android.graphics.Bitmap, android.graphics.Canvas> {
        val px = (size.value * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ALPHA_8)
        return bmp to android.graphics.Canvas(bmp)
    }

    /** Closed wavy circle: radius [r] plus [amp] × cos([lobes]·θ) around ([cx], [cx]), over [sweep] degrees from 12 o'clock. */
    private fun wave(cx: Float, r: Float, amp: Float, lobes: Int, sweep: Float = 360f) = android.graphics.Path().apply {
        val steps = (sweep * 2).toInt().coerceAtLeast(2)
        for (i in 0..steps) {
            val deg = -90f + sweep * i / steps
            val rad = Math.toRadians(deg.toDouble())
            val rr = r + amp * kotlin.math.cos(lobes * (rad + Math.PI / 2)).toFloat()
            val x = cx + rr * kotlin.math.cos(rad).toFloat(); val y = cx + rr * kotlin.math.sin(rad).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        if (sweep >= 360f) close()
    }

    /** The app's play-button cookie (9 soft lobes), filled. */
    fun cookie(ctx: Context, size: Dp): android.graphics.Bitmap {
        val (bmp, cv) = canvas(ctx, size)
        val h = bmp.width / 2f
        cv.drawPath(wave(h, h * 0.92f, h * 0.07f, 9), android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG))
        return bmp
    }

    /** M3 Expressive progress ring: wavy indicator from 12 o'clock, then a gap and the flat, faint track. */
    fun ring(ctx: Context, size: Dp, progress: Float): android.graphics.Bitmap {
        val (bmp, cv) = canvas(ctx, size)
        val s = bmp.width.toFloat()
        val stroke = s * 0.07f
        val amp = s * 0.018f
        val r = s / 2 - stroke / 2 - amp
        val p = progress.coerceIn(0f, 1f)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = stroke; strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }
        val sweep = 360f * p
        // Gap between indicator and track: the round caps plus a little air, in degrees at this radius.
        val gap = Math.toDegrees(((stroke + s * 0.03f) / r).toDouble()).toFloat()
        if (p < 1f) {
            paint.alpha = 64
            val oval = android.graphics.RectF(s / 2 - r, s / 2 - r, s / 2 + r, s / 2 + r)
            if (p == 0f) cv.drawOval(oval, paint)
            else if (360f - sweep > 2 * gap) cv.drawArc(oval, -90f + sweep + gap, 360f - sweep - 2 * gap, false, paint)
        }
        if (p > 0f) {
            paint.alpha = 255
            // Gentle waves: a wavelength of ~30% of the diameter (about 9 around the ring); tighter read as a gear at widget size.
            val lobes = (2 * Math.PI * r / (s * 0.3f)).toInt().coerceAtLeast(6)
            cv.drawPath(wave(s / 2, r, amp, lobes, sweep), paint)
        }
        return bmp
    }
}

/** Widget water button: logs 250 ml for today without opening Form, and waits for the vault write so nothing is lost. */
class AddWaterAction : androidx.glance.appwidget.action.ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: androidx.glance.action.ActionParameters) {
        val store = FormStore.get(context)
        if (store.whenReady { addWater(today(), 250.0) } != null) store.flushNow()
        FormGlance().update(context, glanceId)
    }
}

/** Keeps the receiver class name and provider XML of the old RemoteViews widget, so placed widgets keep working. */
class FormWidget : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FormGlance()

    companion object {
        private var pending: Job? = null

        /** Debounced: store edits come in bursts; one render a second later is plenty. Cheap when no widget is placed. */
        fun updateAll(ctx: Context) {
            val store = FormStore.get(ctx)
            pending?.cancel()
            pending = store.launch {
                delay(1_000)
                if (GlanceAppWidgetManager(ctx).getGlanceIds(FormGlance::class.java).isNotEmpty()) FormGlance().updateAll(ctx)
            }
        }
    }
}
