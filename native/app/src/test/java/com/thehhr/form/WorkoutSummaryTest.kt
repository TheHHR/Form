package com.thehhr.form

import com.thehhr.form.data.ActiveWorkout
import com.thehhr.form.data.Routine
import com.thehhr.form.data.RoutineItem
import com.thehhr.form.data.SetRow
import com.thehhr.form.data.WorkoutLogic
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutSummaryTest {
    private val routine = Routine("r", "Push", items = listOf(
        RoutineItem("bench"), RoutineItem("fly"), RoutineItem("plank", timed = true, unweighted = true), RoutineItem("dip"),
    ))
    private val w = ActiveWorkout(
        date = "2026-12-03", routineId = "r", routineName = "Push", startedAt = 0, pausedAccum = 60_000,
        sets = mapOf(
            "bench" to listOf(SetRow(reps = 10, weight = 80.0, done = true), SetRow(reps = 8, weight = 85.0, done = true)),
            "fly" to listOf(SetRow(reps = 12, weight = 20.0, done = true), SetRow(reps = 12, weight = 20.0)), // partial
            "plank" to listOf(SetRow(duration = 0.0, done = true)), // timed set with no time: not logged
            "dip" to listOf(SetRow(reps = 10, done = true)),
        ),
        skipped = setOf("dip"),
    )

    @Test fun countsWhatTheSessionSaves() {
        val s = WorkoutLogic.summary(w, routine, now = 1_860_000)
        assertEquals(30 * 60_000L, s.elapsedMs) // paused minute left out
        assertEquals(2, s.done)                 // bench and plank (all sets checked); fly is partial, dip skipped
        assertEquals(3, s.total)                // skipped dip doesn't count
        assertEquals(listOf("bench", "fly"), s.logs.map { it.exerciseId }) // empty plank dropped
        assertEquals(3, s.logs.sumOf { it.sets ?: 0 })
        assertEquals(10 * 80.0 + 8 * 85.0 + 12 * 20.0, s.logs.sumOf(WorkoutLogic::volume), 0.001)
    }
}
