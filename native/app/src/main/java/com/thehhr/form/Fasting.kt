package com.thehhr.form

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thehhr.form.data.HealthLogic
import java.time.ZoneId

/** The fasting timer's one alarm: a notification when the running fast reaches its goal. Re-armed with the reminders. */
object Fasting {
    private const val CH = "fasting"
    private const val NOTIFICATION = 40

    private fun alarm(ctx: Context) = PendingIntent.getBroadcast(ctx, 15, Intent(ctx, FastReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, store: FormStore) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarm(ctx))
        val f = HealthLogic.ongoingFast(store.data.health) ?: return
        val at = HealthLogic.timeOf(f.start).plusHours(HealthLogic.fastGoal(store.data.health).toLong()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (at > System.currentTimeMillis()) Alarms.set(ctx, at, alarm(ctx))
    }

    fun notify(ctx: Context, hours: Int) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Fasting", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "When a fast reaches its goal" })
        val n = Notification.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_form)
            .setContentTitle("Fast goal reached")
            .setContentText("$hours hours. End the fast in Form when you eat.")
            .setAutoCancel(true)
            .setContentIntent(RestNotifier.openApp(ctx, MainActivity.ACTION_OPEN_HEALTH))
            .build()
        runCatching { nm.notify(NOTIFICATION, n) }
    }
}

class FastReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val store = FormStore.get(ctx)
        val pending = goAsync()
        store.launch {
            try {
                // Only if that fast is still running (it may have been ended on another device).
                store.whenReady(timeoutMs = 40_000) { if (HealthLogic.ongoingFast(data.health) != null) Fasting.notify(ctx, HealthLogic.fastGoal(data.health)) }
            } finally { pending.finish() }
        }
    }
}
