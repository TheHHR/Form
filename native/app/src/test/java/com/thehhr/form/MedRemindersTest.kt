package com.thehhr.form

import com.thehhr.form.data.DoseLog
import com.thehhr.form.data.Medication
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class MedRemindersTest {
    private val meds = listOf(
        Medication("d", "Vitamin D", times = listOf("08:00"), since = "2026-12-01"),
        Medication("i", "Iron", times = listOf("08:00", "20:00"), since = "2026-12-01"),
    )

    @Test fun nextIsTheNextOpenTimeTodayThenTomorrow() {
        val at = { s: String -> LocalDateTime.parse(s) }
        assertEquals(LocalDate.parse("2026-12-05") to "08:00", MedReminders.next(meds, emptyList(), at("2026-12-05T07:00")))
        assertEquals(LocalDate.parse("2026-12-05") to "20:00", MedReminders.next(meds, emptyList(), at("2026-12-05T08:00"))) // 08:00 is now, not after
        // Iron's evening dose already ticked off: tomorrow morning is next.
        val taken = listOf(DoseLog("2026-12-05", "i", "20:00", true))
        assertEquals(LocalDate.parse("2026-12-06") to "08:00", MedReminders.next(meds, taken, at("2026-12-05T12:00")))
        assertEquals(null, MedReminders.next(emptyList(), emptyList(), at("2026-12-05T12:00")))
    }
}
