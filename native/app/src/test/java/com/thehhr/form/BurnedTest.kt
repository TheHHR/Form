package com.thehhr.form

import com.thehhr.form.data.WorkoutLogic.DaySession
import org.junit.Assert.assertEquals
import org.junit.Test

class BurnedTest {
    private val live = DaySession("Push", 50, 12, 200.0, start = 1_000, end = 2_000)
    private val byHand = DaySession("Workout", 8, 4, 50.0, start = null, end = null)

    @Test fun estimateOnlyWithoutHealthConnect() =
        assertEquals(200.0 to listOf(200.0), HealthSync.burned(listOf(live), null))

    @Test fun estimateReplacesALowerWatchFigureInsteadOfAdding() {
        val (total, burns) = HealthSync.burned(listOf(live, byHand), HealthSync.Activity(8000, 500.0, mapOf(1_000L to 150.0)))
        assertEquals(listOf(200.0, 50.0), burns)
        assertEquals(500 - 150 + 200 + 50.0, total, 0.001)
    }

    @Test fun higherWatchFigureWins() {
        val (total, burns) = HealthSync.burned(listOf(live), HealthSync.Activity(null, 500.0, mapOf(1_000L to 300.0)))
        assertEquals(listOf(300.0), burns)
        assertEquals(500.0, total, 0.001)
    }
}
