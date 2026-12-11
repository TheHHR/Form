package com.thehhr.form

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Reminder alarms go through here. With "Alarms & reminders" access they're exact; medication doses use alarm-clock
 * alarms, which Doze and battery standby never hold back (they show the status-bar alarm icon while one is next).
 * Without the access they fall back to Android's inexact timing, which can come late.
 */
object Alarms {
    fun exactAllowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun set(ctx: Context, at: Long, pi: PendingIntent, clock: Boolean = false) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        runCatching {
            when {
                !exactAllowed(ctx) -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                clock -> am.setAlarmClock(AlarmManager.AlarmClockInfo(at, RestNotifier.openApp(ctx)), pi)
                else -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) } // access revoked between the check and the call
    }

    /** The system page where Form's "Alarms & reminders" access is turned on (Android 12+). */
    fun openAccess(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Fired by the system when the access is granted or revoked (Android 12+). */
    const val ACCESS_CHANGED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
}
