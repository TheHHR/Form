package com.thehhr.form

import com.thehhr.form.data.ProgressLog
import com.thehhr.form.data.Units
import com.thehhr.form.data.WorkoutLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendTest {
    @Test fun weightedLiftTracksTheHeaviestSetPerDay() {
        val logs = listOf(
            ProgressLog("a", "bench", "2026-12-01", sets = 3, setWeights = listOf(60.0, 70.0, 65.0)),
            ProgressLog("b", "bench", "2026-12-01", sets = 1, weight = 72.5), // a second log the same day
            ProgressLog("c", "bench", "2026-12-05", sets = 2, setWeights = listOf(75.0, 0.0)),
            ProgressLog("d", "squat", "2026-12-05", sets = 2, setWeights = listOf(100.0)),
        )
        val t = WorkoutLogic.trend(logs, "bench", Units())!!
        assertEquals("kg", t.unit)
        assertEquals(listOf("2026-12-01" to 72.5, "2026-12-05" to 75.0), t.points)
    }

    @Test fun bodyWeightAndTimedPickTheirOwnMeasure() {
        val reps = listOf(ProgressLog("a", "pullup", "2026-12-01", sets = 3, setReps = listOf(8, 10, 7)))
        assertEquals(listOf("2026-12-01" to 10.0), WorkoutLogic.trend(reps, "pullup", Units())!!.points)
        val run = listOf(ProgressLog("r", "run", "2026-12-02", intervals = 2, setDurations = listOf(10.0, 12.0), setDistances = listOf(2.0, 2.5)))
        val t = WorkoutLogic.trend(run, "run", Units(distance = "mi"))!!
        assertEquals("mi", t.unit)
        assertEquals(listOf("2026-12-02" to 4.5), t.points)
        assertNull(WorkoutLogic.trend(run, "bench", Units()))
    }
}
