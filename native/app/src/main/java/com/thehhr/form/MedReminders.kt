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
 * Medication reminders: one exact alarm at the next time a dose is due and not yet ticked off. Its notification lists
 * that time's doses with a "Taken" action. Re-armed whenever medications or doses change, on app start and after boot.
 */
object MedReminders {
    private const val CH = "medications"
    /** Each dose time has its own notification (tag = date, id from the time), so a later one never replaces an earlier one. */
    private fun id(time: String) = 3000 + HealthLogic.minutes(time)
    const val EXTRA_DATE = "date"
    const val EXTRA_TIME = "time"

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

    private fun alarmIntent(ctx: Context, date: String? = null, time: String? = null) = PendingIntent.getBroadcast(ctx, 11,
        Intent(ctx, MedReminderReceiver::class.java).putExtra(EXTRA_DATE, date).putExtra(EXTRA_TIME, time),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, store: FormStore) {
        val alarm = ctx.getSystemService(AlarmManager::class.java)
        alarm.cancel(alarmIntent(ctx))
        if (!store.device.medReminders) return
        val h = store.data.health
        val (date, time) = next(h.medications, h.doses, LocalDateTime.now()) ?: return
        val millis = date.atTime(LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = alarmIntent(ctx, date.toString(), time)
        // Exact, like the workout reminder: Doze and standby buckets defer inexact alarms by hours.
        if (android.os.Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
    }

    fun notify(ctx: Context, date: String, time: String, due: List<HealthLogic.Dose>) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Medication reminders", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "When a dose is due" })
        // The data URI makes each day's intent its own: yesterday's 08:00 "Taken" must not tick today's dose.
        val taken = PendingIntent.getBroadcast(ctx, id(time),
            Intent(ctx, MedTakenReceiver::class.java).setData(android.net.Uri.parse("form-dose://$date/$time")).putExtra(EXTRA_DATE, date).putExtra(EXTRA_TIME, time),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_form)
            .setContentTitle("Medication · $time")
            .setContentText(due.joinToString(", ") { d -> d.med.name + if (d.med.dose.isNotBlank()) " ${d.med.dose}" else "" })
            .setAutoCancel(true)
            .setContentIntent(RestNotifier.openApp(ctx))
            .addAction(Notification.Action.Builder(null, "Taken", taken).build())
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
        val store = FormStore.get(ctx)
        val pending = goAsync()
        store.launch {
            try {
                // A cold process loads the vault first; ticked-off doses (on another device too) stay quiet.
                store.whenReady(timeoutMs = 40_000) {
                    if (date != null && time != null) MedReminders.open(this, date, time).takeIf { it.isNotEmpty() }?.let { MedReminders.notify(ctx, date, time, it) }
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
