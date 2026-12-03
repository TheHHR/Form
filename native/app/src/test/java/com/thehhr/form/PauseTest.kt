package com.thehhr.form

import com.thehhr.form.data.ActiveWorkout
import com.thehhr.form.data.Rest
import com.thehhr.form.data.WorkoutLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PauseTest {
    private val base = ActiveWorkout("2026-12-03", "r", "Push", startedAt = 0)
    private fun rest(endsAt: Long) = Rest(endsAt, 60, "sets", "bench")

    @Test fun endedRestStaysEndedAcrossPauseAndResume() {
        // Rest ended at 100 s, paused at 130 s (set clock at 30 s), resumed at 200 s.
        val w = base.copy(rest = rest(100_000))
        val paused = WorkoutLogic.pause(w, 130_000)
        assertNull(paused.rest!!.pausedRemaining) // not turned into a 0-second frozen rest
        val back = WorkoutLogic.resume(paused, 200_000)
        assertNull(back.rest)                      // no "Rest" flash, no second end beep
        assertEquals(170_000L, back.setClockFrom)  // set clock continues at 30 s, pause left out
        assertEquals(70_000L, back.pausedAccum)
    }

    @Test fun runningRestFreezesAndContinues() {
        val paused = WorkoutLogic.pause(base.copy(rest = rest(100_000)), 70_000)
        assertEquals(30_000L, paused.rest!!.pausedRemaining)
        val back = WorkoutLogic.resume(paused, 500_000)
        assertEquals(530_000L, back.rest!!.endsAt)
        assertNull(back.rest!!.pausedRemaining)
    }

    @Test fun repeatedPauseResumeDoesNotDrift() {
        var w = base.copy(rest = rest(100_000))
        var t = 120_000L
        repeat(5) { w = WorkoutLogic.pause(w, t); t += 1_000; w = WorkoutLogic.resume(w, t); t += 1_000 }
        assertNull(w.rest)
        assertEquals(105_000L, w.setClockFrom) // keeps counting with every pause left out, never reset to 0
    }

    @Test fun restSkippedDuringPauseCountsFromResume() {
        val paused = WorkoutLogic.pause(base, 50_000).copy(setClockFrom = 60_000) // Skip pressed while paused
        assertEquals(90_000L, WorkoutLogic.resume(paused, 90_000).setClockFrom)
    }

    @Test fun restStartedWhilePausedWaitsForResume() {
        val paused = WorkoutLogic.pause(base, 10_000)
        val held = WorkoutLogic.holdIfPaused(paused.copy(rest = rest(12_000 + 60_000)), 12_000)
        assertEquals(60_000L, held.rest!!.pausedRemaining)
        assertEquals(80_000L + 60_000, WorkoutLogic.resume(held, 80_000).rest!!.endsAt)
    }
}
