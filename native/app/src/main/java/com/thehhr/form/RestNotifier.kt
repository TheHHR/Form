package com.thehhr.form

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.thehhr.form.data.WorkoutLogic
import com.thehhr.form.ui.accentArgb
import com.thehhr.form.ui.exTitle
import kotlinx.coroutines.launch

/** True while MainActivity is on screen (the in-app rest cue handles alerts then). */
object AppVisibility { @Volatile var visible = false }

/**
 * Ongoing workout notification (lock screen + shade) that counts the rest down, with +30s / Skip / Log set,
 * plus an exact alarm that buzzes when rest ends while the screen is off. No foreground service needed.
 */
object RestNotifier {
    private const val CH_WORKOUT = "workout"
    private const val CH_REST_DONE = "rest_done"
    private const val ID_WORKOUT = 1
    private const val ID_REST_DONE = 2
    const val ACTION_EXTEND = "com.thehhr.form.REST_EXTEND"
    const val ACTION_SKIP = "com.thehhr.form.REST_SKIP"
    const val ACTION_LOG = "com.thehhr.form.LOG_SET"
    const val ACTION_ALARM = "com.thehhr.form.REST_ALARM"
    const val ACTION_SET_DONE = "com.thehhr.form.SET_DONE"
    const val ACTION_PAUSE = "com.thehhr.form.PAUSE"
    const val ACTION_SKIP_EXERCISE = "com.thehhr.form.SKIP_EXERCISE"
    const val ID_LIVE = ID_WORKOUT
    private const val DONE_GREEN = 0xFF30D158.toInt()

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_WORKOUT, "Active workout", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Rest countdown and quick actions while you train"
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_REST_DONE, "Rest finished", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerts when a rest period ends"
            setSound(null, null) // the app beeps itself, honouring the "Rest sound" setting
            enableVibration(false) // the app vibrates itself with its own pattern
        })
        Reminders.channel(ctx)
    }

    private fun broadcast(ctx: Context, action: String, code: Int) = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, RestReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun openApp(ctx: Context, action: String? = null): PendingIntent = PendingIntent.getActivity(
        ctx, action.hashCode(), LinkActivity.intent(ctx, action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * The live workout notification (Android 16 Live Update when the system allows promotion, which One UI shows in
     * the Now Bar; a normal ongoing notification before). One clock: elapsed workout time, or the rest / set-timer
     * countdown while one runs. Title is the exercise or Rest; Pause/Resume plus up to two actions.
     */
    fun build(ctx: Context, store: FormStore): Notification? {
        val w = store.workout ?: return null
        channels(ctx)
        val now = System.currentTimeMillis()
        val routine = store.data.routines.firstOrNull { it.id == w.routineId }
        val entries = routine?.let { r -> WorkoutLogic.entries(w, r).map { it.item }.filter { it.exerciseId !in w.skipped } }.orEmpty()
        val next = routine?.let { WorkoutLogic.nextTarget(w, it) }
        val current = next?.let { exTitle(store.exercise(it.exerciseId)) }
        val rest = w.rest?.takeIf { it.pausedRemaining == null && !w.paused && it.endsAt > now }
        val done = entries.count { w.complete(it.exerciseId) }
        val exercises = "$done/${entries.size} exercises"
        val setsDone = entries.sumOf { w.rows(it.exerciseId).count { r -> r.done } }
        val set = next?.let { n -> val rows = w.rows(n.exerciseId); (rows.count { it.done } + 1).coerceAtMost(rows.size) to rows.size }
        val accent = accentArgb(ctx, store.data.prefs.accent, store.dynamicColor)

        // Segmented bar (the Now Bar and Android 16 draw it; older Android falls back to a plain bar): one segment per
        // exercise, as long as its sets, green once every set is checked.
        // shortcut: over 10 exercises it is one plain segment, as the platform's segment cap isn't documented.
        val segments = entries.map { e ->
            NotificationCompat.ProgressStyle.Segment(w.rows(e.exerciseId).size.coerceAtLeast(1)).setColor(if (w.complete(e.exerciseId)) DONE_GREEN else accent)
        }.takeIf { it.size in 1..10 } ?: listOf(NotificationCompat.ProgressStyle.Segment(entries.sumOf { w.rows(it.exerciseId).size }.coerceAtLeast(1)).setColor(accent))

        // Title says what's happening now, the text what's next; the routine name sits in the header.
        val b = NotificationCompat.Builder(ctx, CH_WORKOUT)
            .setSmallIcon(R.drawable.ic_stat_form)
            .setSubText(w.routineName)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx, MainActivity.ACTION_OPEN_WORKOUT))
            .setColorized(false) // promotion requires a non-colorized notification
            .setRequestPromotedOngoing(true) // Live Update on Android 16+ (One UI 8 shows these in the Now Bar), ignored before
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setStyle(NotificationCompat.ProgressStyle().setProgressSegments(segments).setProgress(setsDone))
            .addAction(0, if (w.paused) "Resume" else "Pause", broadcast(ctx, ACTION_PAUSE, 6))
        // One UI colours the Now Bar card and the status-bar chip from setColor, and ignores the bar's segment colours.
        // Unset, it uses the system (wallpaper) palette, which is right when the app follows the wallpaper too; with a
        // chosen accent the card showed no Form colour at all, so the accent goes here then.
        if (!store.dynamicColor) b.setColor(accent)
        when {
            w.paused -> b.setContentTitle("Paused").setContentText(exercises).setShowWhen(false).setShortCriticalText("Paused")
            rest?.type == "set" -> {
                val ex = rest.exerciseId?.let { exTitle(store.exercise(it)) } ?: "Set"
                b.setContentTitle(ex).setContentText("Set ${(rest.setIndex ?: 0) + 1} · timer running").setShortCriticalText("Set")
                    .setWhen(rest.endsAt).setUsesChronometer(true).setChronometerCountDown(true)
                    .addAction(0, "Finish set", broadcast(ctx, ACTION_SET_DONE, 5))
            }
            rest != null -> {
                b.setContentTitle(if (rest.warmup) "Warm-up" else "Rest")
                    .setContentText(current?.let { "Next: $it" + (set?.let { (n, of) -> " · set $n of $of" } ?: "") } ?: exercises)
                    .setShortCriticalText(if (rest.warmup) "Warm" else "Rest")
                    .setWhen(rest.endsAt).setUsesChronometer(true).setChronometerCountDown(true)
                    .addAction(0, "+30s", broadcast(ctx, ACTION_EXTEND, 1))
                    .addAction(0, "Skip rest", broadcast(ctx, ACTION_SKIP, 2))
            }
            else -> {
                b.setContentTitle(current ?: "All done")
                    .setContentText(set?.let { (n, of) -> "Set $n of $of · $exercises" } ?: "Tap to finish")
                    .setShortCriticalText(set?.let { (n, of) -> "$n/$of" } ?: "Done")
                    .setWhen(now - w.elapsedMs(now)).setUsesChronometer(true)
                if (next != null) b.addAction(0, "Log set", broadcast(ctx, ACTION_LOG, 4))
                    .addAction(0, "Skip", broadcast(ctx, ACTION_SKIP_EXERCISE, 7))
            }
        }
        return b.build()
    }

    fun sync(ctx: Context, store: FormStore) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val alarm = ctx.getSystemService(AlarmManager::class.java)
        val alarmPi = broadcast(ctx, ACTION_ALARM, 3)
        val w = store.workout
        if (w == null) {
            alarm.cancel(alarmPi)
            if (WorkoutService.running) ctx.stopService(Intent(ctx, WorkoutService::class.java))
            nm.cancel(ID_WORKOUT)
            return
        }
        // Start the foreground service once; afterwards just re-post the same notification id.
        if (WorkoutService.running) build(ctx, store)?.let { runCatching { nm.notify(ID_WORKOUT, it) } }
        else try {
            androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, WorkoutService::class.java))
        } catch (e: IllegalStateException) {
            // Background start not allowed (e.g. a cold receiver): fall back to a plain ongoing notification.
            build(ctx, store)?.let { runCatching { nm.notify(ID_WORKOUT, it) } }
        }

        val rest = w.rest?.takeIf { it.pausedRemaining == null && !w.paused }
        val now = System.currentTimeMillis()
        alarm.cancel(alarmPi)
        if (rest != null && rest.endsAt > now) {
            if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, rest.endsAt, alarmPi)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, rest.endsAt, alarmPi)
        }
    }

    fun restOver(ctx: Context, store: FormStore, title: String = "Rest over") {
        val w = store.workout ?: return
        if (AppVisibility.visible) return
        Haptics.restEnd(ctx, store.data.prefs.restSound)
        val routine = store.data.routines.firstOrNull { it.id == w.routineId }
        val next = routine?.let { WorkoutLogic.nextTarget(w, it) }?.let { exTitle(store.exercise(it.exerciseId)) }
        val n = Notification.Builder(ctx, CH_REST_DONE)
            .setSmallIcon(R.drawable.ic_stat_form)
            .setContentTitle(title)
            .setContentText(next?.let { "Up next: $it" } ?: "Back to it")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setContentIntent(openApp(ctx))
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID_REST_DONE, n) }
    }
}

/** Notification actions and the rest-over alarm. Not exported: only our own PendingIntents reach it. */
class RestReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val store = FormStore.get(ctx)
        val pending = goAsync()
        store.launch {
            try {
                when (intent.action) {
                    RestNotifier.ACTION_ALARM -> {
                        val r = store.workout?.rest
                        if (r?.type == "set") {
                            // Set timer ran out: check the set (which starts the normal rest), then alert.
                            store.whenReady { completeSetTimer(r.endsAt) }
                            RestNotifier.restOver(ctx, store, title = "Set ${(r.setIndex ?: 0) + 1} done")
                        } else RestNotifier.restOver(ctx, store)
                        // A rest ending changes nothing in the store, so nothing re-posted the live notification: its
                        // status-bar chip kept saying "Rest" until tapped. Same for the widget's countdown.
                        store.whenReady { RestNotifier.sync(ctx, this) }
                        FormWidget.updateAll(ctx)
                    }
                    RestNotifier.ACTION_SET_DONE -> store.whenReady { completeSetTimer() }
                    RestNotifier.ACTION_PAUSE -> store.whenReady { togglePause() }
                    RestNotifier.ACTION_EXTEND -> store.whenReady { extendRest(30) }
                    RestNotifier.ACTION_SKIP -> store.whenReady { skipRest() }
                    RestNotifier.ACTION_LOG -> store.whenReady { logNextSet() }
                    RestNotifier.ACTION_SKIP_EXERCISE -> store.whenReady { skipCurrentExercise() }
                }
            } finally { pending.finish() }
        }
    }
}
