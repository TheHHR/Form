package com.thehhr.form

import com.thehhr.form.data.Routine
import com.thehhr.form.data.VaultData
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FormCalendarTest {
    private val data = VaultData(
        routines = listOf(Routine("push", "Push"), Routine("legs", "Legs")),
        // 0 = Sunday. "gone" was deleted: no event for it.
        schedule = mapOf(1 to "push", 4 to "push", 0 to "legs", 3 to "gone"),
    )

    @Test fun oneWeeklyEventPerRoutineStartingOnAScheduledDay() {
        val today = LocalDate.of(2026, 12, 3) // a Thursday
        val e = FormCalendar.events(data, 18 * 60 + 30, today)
        assertEquals(listOf("Legs", "Push"), e.map { it.title })
        assertEquals("FREQ=WEEKLY;BYDAY=SU", e[0].rrule)
        assertEquals(LocalDateTime.of(2026, 12, 6, 18, 30), e[0].start) // next Sunday
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TH", e[1].rrule)
        assertEquals(LocalDateTime.of(2026, 12, 3, 18, 30), e[1].start) // today is a Thursday
    }

    @Test fun emptyScheduleHasNoEvents() {
        assertEquals(emptyList<FormCalendar.Event>(), FormCalendar.events(VaultData(), 600, LocalDate.of(2026, 12, 3)))
    }
}
