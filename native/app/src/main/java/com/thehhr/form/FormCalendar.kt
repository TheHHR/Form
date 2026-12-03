package com.thehhr.form

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.compose.ui.graphics.toArgb
import com.thehhr.form.data.VaultData
import com.thehhr.form.ui.Accents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Optional on-device "Form" calendar (local account, never synced to a server): one weekly event per scheduled
 * routine at the reminder time, rewritten when the schedule, a routine name, the reminder time or the time zone changes.
 * Every write is scoped to that one calendar's id, so the user's other calendars are never touched.
 */
object FormCalendar {
    private const val ACCOUNT = "Form"
    private val DAYS = listOf("SU", "MO", "TU", "WE", "TH", "FR", "SA") // schedule key 0 = Sunday
    val permissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    data class Event(val title: String, val rrule: String, val start: LocalDateTime)

    /** One weekly event per routine, first on the next scheduled day from [today] (today included), [minutes] after midnight. */
    fun events(data: VaultData, minutes: Int, today: LocalDate): List<Event> =
        data.schedule.entries.groupBy({ it.value }, { it.key }).mapNotNull { (id, keys) ->
            val routine = data.routines.firstOrNull { it.id == id } ?: return@mapNotNull null
            val days = keys.filter { it in 0..6 }.sorted().ifEmpty { return@mapNotNull null }
            // DTSTART must fall on a BYDAY day, or calendars show an extra event on the start date.
            val first = (0L..6L).map(today::plusDays).first { it.dayOfWeek.value % 7 in days }
            Event(routine.name, "FREQ=WEEKLY;BYDAY=" + days.joinToString(",") { DAYS[it] }, first.atStartOfDay().plusMinutes(minutes.toLong()))
        }.sortedBy { it.title }

    fun granted(ctx: Context) = permissions.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Rewrites the calendar when what it shows changed; no-op when off, not permitted or unchanged. */
    fun sync(store: FormStore) {
        val ctx = store.app
        val device = store.device
        if (!device.calendarSync || !granted(ctx)) return
        val zone = ZoneId.systemDefault()
        val list = events(store.data, device.reminderMinutes, LocalDate.now(zone))
        // Start dates are left out so the next day doesn't count as a change.
        val sig = list.joinToString("|") { "${it.title}/${it.rrule}" } + "@${device.reminderMinutes}/${zone.id}"
        if (sig == device.calendarSig) return
        device.calendarSig = sig
        val color = (Accents[store.data.prefs.accent] ?: Accents.getValue("blue")).first.toArgb()
        store.launch {
            withContext(Dispatchers.IO) {
                runCatching { synchronized(this@FormCalendar) { write(ctx.contentResolver, list, zone, color) } }
                    .onFailure { device.calendarSig = null } // retry on the next change
            }
        }
    }

    /** Deletes the Form calendar and its events. */
    fun remove(store: FormStore) {
        store.device.calendarSig = null
        val ctx = store.app
        if (!granted(ctx)) return
        store.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    synchronized(this@FormCalendar) {
                        val cr = ctx.contentResolver
                        calendarId(cr)?.let { cr.delete(asSync(Calendars.CONTENT_URI), "${Calendars._ID} = ?", arrayOf(it.toString())) }
                    }
                }
            }
        }
    }

    private fun write(cr: ContentResolver, list: List<Event>, zone: ZoneId, color: Int) {
        val id = calendarId(cr) ?: create(cr, zone, color) ?: return
        cr.delete(asSync(Events.CONTENT_URI), "${Events.CALENDAR_ID} = ?", arrayOf(id.toString()))
        list.forEach { e ->
            cr.insert(asSync(Events.CONTENT_URI), ContentValues().apply {
                put(Events.CALENDAR_ID, id)
                put(Events.TITLE, e.title)
                put(Events.DESCRIPTION, "Scheduled in Form")
                put(Events.DTSTART, e.start.atZone(zone).toInstant().toEpochMilli())
                put(Events.DURATION, "PT1H") // shortcut: a fixed hour, the schedule has no session length
                put(Events.RRULE, e.rrule)
                put(Events.EVENT_TIMEZONE, zone.id)
                put(Events.HAS_ALARM, 0) // Form's own reminder already nudges
            })
        }
    }

    /** Only our own calendar: the account name and the local type together. */
    private fun calendarId(cr: ContentResolver): Long? = cr.query(
        Calendars.CONTENT_URI, arrayOf(Calendars._ID),
        "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?", arrayOf(ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL), null,
    )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun create(cr: ContentResolver, zone: ZoneId, color: Int): Long? = cr.insert(asSync(Calendars.CONTENT_URI), ContentValues().apply {
        put(Calendars.ACCOUNT_NAME, ACCOUNT)
        put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        put(Calendars.NAME, "form")
        put(Calendars.CALENDAR_DISPLAY_NAME, "Form")
        put(Calendars.CALENDAR_COLOR, color)
        put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
        put(Calendars.OWNER_ACCOUNT, ACCOUNT)
        put(Calendars.VISIBLE, 1)
        put(Calendars.SYNC_EVENTS, 1)
        put(Calendars.CALENDAR_TIME_ZONE, zone.id)
    })?.lastPathSegment?.toLongOrNull()

    /** Local calendars are written as their own sync adapter, so deletes are real deletes. */
    private fun asSync(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()
}
