package com.thehhr.form

import com.thehhr.form.data.ProgressLog
import com.thehhr.form.data.Routine
import com.thehhr.form.data.RoutineItem
import com.thehhr.form.data.VaultData
import com.thehhr.form.data.WorkoutLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class DaySessionsTest {
    private val start = 1_764_770_000_000L
    private val data = VaultData(
        routines = listOf(Routine("p", "Push", items = listOf(RoutineItem("bench"), RoutineItem("fly"), RoutineItem("dip"))), Routine("l", "Legs", items = listOf(RoutineItem("squat")))),
        logs = listOf(
            // Live session: bench + fly, last set 50 min after the start.
            ProgressLog("a", "bench", "2026-12-03", sets = 3, createdAt = start + 30 * 60_000, sessionId = "$start"),
            ProgressLog("b", "fly", "2026-12-03", sets = 2, createdAt = start + 50 * 60_000, sessionId = "$start"),
            // Logged by hand, no routine shares it.
            ProgressLog("c", "curl", "2026-12-03", sets = 4, createdAt = start),
            ProgressLog("d", "squat", "2026-12-02", sets = 5, createdAt = start),
        ),
    )

    @Test fun groupsTheDayBySession() {
        val s = WorkoutLogic.daySessions(data, "2026-12-03", kg = 80.0)
        assertEquals(listOf("Push", "Workout"), s.map { it.name })
        assertEquals(50, s[0].minutes)
        assertEquals(5, s[0].sets)
        assertEquals(4.0 * 80 * 50 / 60, s[0].kcal, 0.001) // net MET 4
        assertEquals(start, s[0].start)
        assertEquals(8, s[1].minutes) // 4 hand-logged sets × 2 min
        assertEquals(null, s[1].start)
    }

    @Test fun restDayHasNone() {
        assertEquals(emptyList<WorkoutLogic.DaySession>(), WorkoutLogic.daySessions(data, "2026-12-01", 80.0))
    }
}
