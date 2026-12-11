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
        // Net MET 2.5 over the burn minutes: 50 min shown, but 5 sets count at most 5 × 3 + 10 = 25.
        assertEquals(2.5 * 80 * 25 / 60, s[0].kcal, 0.001)
        assertEquals(25, WorkoutLogic.burnMinutes(50, 5))
        assertEquals(40, WorkoutLogic.burnMinutes(40, 20)) // a real 40-minute session of 20 sets counts whole
        assertEquals(start, s[0].start)
        assertEquals(8, s[1].minutes) // 4 hand-logged sets × 2 min
        assertEquals(null, s[1].start)
    }

    @Test fun namesEachSessionByTheRoutineItRan() {
        // Push and Push B share bench + fly, so guessing from the exercises named both of the day's sessions "Push".
        val later = start + 3 * 3_600_000
        val d = VaultData(
            routines = listOf(Routine("p", "Push", items = listOf(RoutineItem("bench"), RoutineItem("fly"), RoutineItem("dip"))),
                Routine("q", "Push B", items = listOf(RoutineItem("bench"), RoutineItem("fly")))),
            logs = listOf(
                ProgressLog("a", "bench", "2026-12-03", sets = 3, createdAt = start + 600_000, sessionId = "$start", routine = "Push"),
                ProgressLog("b", "bench", "2026-12-03", sets = 3, createdAt = later + 600_000, sessionId = "$later", routine = "Push B"),
                // Older logs carry no routine: the bench + fly tie goes to Push B, the routine with nothing left undone.
                ProgressLog("c", "bench", "2026-12-04", sets = 3, createdAt = start, sessionId = "$start"),
                ProgressLog("d", "fly", "2026-12-04", sets = 3, createdAt = start, sessionId = "$start"),
            ),
        )
        assertEquals(listOf("Push", "Push B"), WorkoutLogic.daySessions(d, "2026-12-03", 80.0).map { it.name })
        assertEquals(listOf("Push B"), WorkoutLogic.daySessions(d, "2026-12-04", 80.0).map { it.name })
    }

    @Test fun olderSessionTiesGoToThatDaysScheduledRoutine() {
        // Two routines with the same exercises: only the schedule can tell an older (routine-less) session apart.
        val day = "2026-12-04"
        val dow = java.time.LocalDate.parse(day).dayOfWeek.value % 7
        val routines = listOf(Routine("a", "Upper A", items = listOf(RoutineItem("bench"), RoutineItem("row"))),
            Routine("b", "Upper B", items = listOf(RoutineItem("bench"), RoutineItem("row"))))
        val logs = listOf(ProgressLog("x", "bench", day, sets = 3, createdAt = start, sessionId = "$start"),
            ProgressLog("y", "row", day, sets = 3, createdAt = start, sessionId = "$start"))
        assertEquals("Upper B", WorkoutLogic.daySessions(VaultData(routines = routines, logs = logs, schedule = mapOf(dow to "b")), day, 80.0).single().name)
        assertEquals("Upper A", WorkoutLogic.daySessions(VaultData(routines = routines, logs = logs, schedule = mapOf(dow to "a")), day, 80.0).single().name)
    }

    @Test fun restDayHasNone() {
        assertEquals(emptyList<WorkoutLogic.DaySession>(), WorkoutLogic.daySessions(data, "2026-12-01", 80.0))
    }
}
