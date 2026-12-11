package com.thehhr.form

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thehhr.form.data.DoseLog
import com.thehhr.form.data.HealthLogic
import com.thehhr.form.data.Medication
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Medication reminders: one alarm-clock alarm at the next time a dose is due and not yet ticked off (on time even in Doze
 * or battery saving, given "Alarms & reminders" access; see [Alarms]). The alarm carries the reminder's text, so it posts
 * at once without waiting for the vault to load. Its notification has Taken and Snooze. Re-armed whenever medications or
 * doses change, on app start and resume, after boot or an update, and when the access changes.
 */
object MedReminders {
    private const val CH = "medications"
    /** Each dose time has its own notification (tag = date, id from the time), so a later one never replaces an earlier one. */
    private fun id(time: String) = 3000 + HealthLogic.minutes(time)
    const val EXTRA_DATE = "date"
    const val EXTRA_TIME = "time"
    const val EXTRA_TEXT = "text"
    const val SNOOZE_MIN = 10

    /** The next date and "HH:mm" after [now] (today, else tomorrow) with a dose still open, or null. */
    fun next(meds: List<Medication>, doses: List<DoseLog>, now: LocalDateTime): Pair<LocalDate, String>? {
        for (offset in 0L..1L) {
            val day = now.toLocalDate().plusDays(offset)
            val time = HealthLogic.dosesOn(meds, doses, day.toString()).filter { it.log == null }.map { it.time }.distinct().sorted()
                .firstOrNull { day.atTime(LocalTime.parse(it)).isAfter(now) }
            if (time != null) return day to time
        }
        return null
    }

    /** "Vitamin D 1000 IU, Iron": what a reminder lists. */
    fun text(due: List<HealthLogic.Dose>) = due.joinToString(", ") { d -> d.med.name + if (d.med.dose.isNotBlank()) " ${d.med.dose}" else "" }

    /** The schedule's alarm, or (with [snooze]) a one-off snoozed copy with its own identity, so re-arming never cancels it. */
    private fun alarmIntent(ctx: Context, date: String? = null, time: String? = null, text: String? = null, snooze: Boolean = false): PendingIntent {
        val intent = Intent(ctx, MedReminderReceiver::class.java).putExtra(EXTRA_DATE, date).putExtra(EXTRA_TIME, time).putExtra(EXTRA_TEXT, text)
        if (snooze) intent.data = android.net.Uri.parse("form-snooze://$date/$time")
        return PendingIntent.getBroadcast(ctx, if (snooze) 14 else 11, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun schedule(ctx: Context, store: FormStore) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
        if (!store.device.medReminders) return
        val h = store.data.health
        val (date, time) = next(h.medications, h.doses, LocalDateTime.now()) ?: return
        val due = HealthLogic.dosesOn(h.medications, h.doses, date.toString()).filter { it.time == time && it.log == null }
        val at = date.atTime(LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        Alarms.set(ctx, at, alarmIntent(ctx, date.toString(), time, text(due)), clock = true)
    }

    /** Snooze: the reminder goes away and comes back in [SNOOZE_MIN] minutes. shortcut: a snooze doesn't survive a reboot. */
    fun snooze(ctx: Context, date: String, time: String, text: String?) {
        cancel(ctx, date, time)
        Alarms.set(ctx, System.currentTimeMillis() + SNOOZE_MIN * 60_000L, alarmIntent(ctx, date, time, text, snooze = true), clock = true)
    }

    fun notify(ctx: Context, date: String, time: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Medication reminders", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "When a dose is due" })
        // The data URI makes each day's intents their own: yesterday's 08:00 "Taken" must not tick today's dose.
        fun action(receiver: Class<out BroadcastReceiver>) = PendingIntent.getBroadcast(ctx, id(time),
            Intent(ctx, receiver).setData(android.net.Uri.parse("form-dose://$date/$time"))
                .putExtra(EXTRA_DATE, date).putExtra(EXTRA_TIME, time).putExtra(EXTRA_TEXT, text),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_form)
            .setContentTitle("Medication · $time")
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(RestNotifier.openApp(ctx, MainActivity.ACTION_OPEN_HEALTH)) // the dose is on the Health page
            .addAction(Notification.Action.Builder(null, "Taken", action(MedTakenReceiver::class.java)).build())
            .addAction(Notification.Action.Builder(null, "Snooze $SNOOZE_MIN min", action(MedSnoozeReceiver::class.java)).build())
            .build()
        runCatching { nm.notify(date, id(time), n) }
    }

    /** Clears the reminder for [date] at [time] (all of its doses are ticked off now). */
    fun cancel(ctx: Context, date: String, time: String) { ctx.getSystemService(NotificationManager::class.java).cancel(date, id(time)) }

    /** Whether Form may post notifications at all (Android 13+ asks; anyone can turn them off in system settings). */
    fun allowed(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** The doses at [time] on [date] that are still open. */
    fun open(store: FormStore, date: String, time: String) =
        HealthLogic.dosesOn(store.data.health.medications, store.data.health.doses, date).filter { it.time == time && it.log == null }
}

class MedReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val date = intent.getStringExtra(MedReminders.EXTRA_DATE)
        val time = intent.getStringExtra(MedReminders.EXTRA_TIME)
        val text = intent.getStringExtra(MedReminders.EXTRA_TEXT)
        // Post straight from the alarm: a cold start loading the vault first made reminders late.
        if (date != null && time != null && !text.isNullOrEmpty()) MedReminders.notify(ctx, date, time, text)
        val store = FormStore.get(ctx)
        val pending = goAsync()
        store.launch {
            try {
                store.whenReady(timeoutMs = 40_000) {
                    if (date != null && time != null) {
                        val open = MedReminders.open(this, date, time)
                        // Ticked off in the meantime (here or on another device): take it back down.
                        if (open.isEmpty()) MedReminders.cancel(ctx, date, time)
                        else if (text.isNullOrEmpty()) MedReminders.notify(ctx, date, time, MedReminders.text(open))
                    }
                    MedReminders.schedule(ctx, this)
                }
            } finally { pending.finish() }
        }
    }
}

/** "Taken" on the reminder: ticks off that time's open doses. */
class MedTakenReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val date = intent.getStringExtra(MedReminders.EXTRA_DATE) ?: return
        val time = intent.getStringExtra(MedReminders.EXTRA_TIME) ?: return
        MedReminders.cancel(ctx, date, time)
        val store = FormStore.get(ctx)
        val pending = goAsync()
        store.launch {
            try {
                store.whenReady(timeoutMs = 40_000) { MedReminders.open(this, date, time).forEach { logDose(date, it.med.id, time, true) } }
            } finally { pending.finish() }
        }
    }
}

/** "Snooze" on the reminder: it comes back in a few minutes. */
class MedSnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val date = intent.getStringExtra(MedReminders.EXTRA_DATE) ?: return
        val time = intent.getStringExtra(MedReminders.EXTRA_TIME) ?: return
        MedReminders.snooze(ctx, date, time, intent.getStringExtra(MedReminders.EXTRA_TEXT))
    }
}
