package com.thehhr.form

import com.thehhr.form.data.HealthLog
import com.thehhr.form.data.RecoveryDay
import com.thehhr.form.ui.HealthTrends
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthTrendsTest {
    private val h = HealthLog(recovery = mapOf(
        "2026-12-03" to RecoveryDay(sleepMin = 440, restingHr = 54),
        "2026-12-01" to RecoveryDay(sleepMin = 405),
        "2026-12-02" to RecoveryDay(restingHr = 57), // no sleep that night
    ))

    @Test fun sleepIsHoursPerNightOldestFirst() {
        assertEquals(listOf("2026-12-01" to 6.8, "2026-12-03" to 7.3), HealthTrends.sleep(h).points)
        assertEquals(listOf("2026-12-02" to 57.0, "2026-12-03" to 54.0), HealthTrends.resting(h).points)
        assertEquals(listOf("2026-12-03" to 7.3), HealthTrends.sleep(h, days = 1).points)
    }

    @Test fun durationReadsAsHoursAndMinutes() {
        assertEquals("7h 20m", HealthTrends.duration(440))
        assertEquals("6h 05m", HealthTrends.duration(365))
    }
}
