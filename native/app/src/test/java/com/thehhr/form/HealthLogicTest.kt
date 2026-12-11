package com.thehhr.form

import com.thehhr.form.data.DoseLog
import com.thehhr.form.data.HealthLogic
import com.thehhr.form.data.Medication
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthLogicTest {
    private fun cat(s: Int, d: Int) = HealthLogic.bpCategory(s, d).label

    @Test fun bloodPressureFollowsTheAccAhaRanges() {
        assertEquals("Normal", cat(115, 75))
        assertEquals("Elevated", cat(125, 75))
        assertEquals("High, stage 1", cat(132, 70))
        assertEquals("High, stage 1", cat(118, 84)) // either number alone sets the stage
        assertEquals("High, stage 2", cat(145, 85))
        assertEquals("High, stage 2", cat(125, 95))
        assertEquals("Hypertensive crisis", cat(185, 100))
        assertEquals("Hypertensive crisis", cat(150, 125))
        assertEquals("Low", cat(85, 55))
        assertEquals(3, HealthLogic.bpCategory(190, 100).level)
    }

    private val vitD = Medication("d", "Vitamin D", "1000 IU", listOf("08:00"), since = "2026-12-01")
    private val iron = Medication("i", "Iron", times = listOf("07:30", "20:00"), since = "2026-12-05")

    @Test fun dosesOnADayAreInTimeOrderWithWhatWasLogged() {
        val doses = listOf(DoseLog("2026-12-05", "d", "08:00", true), DoseLog("2026-12-04", "i", "07:30", true))
        val day = HealthLogic.dosesOn(listOf(vitD, iron), doses, "2026-12-05")
        assertEquals(listOf("07:30", "08:00", "20:00"), day.map { it.time })
        assertEquals(listOf(null, true, null), day.map { it.log?.taken })
        // Iron starts on the 5th: nothing due before it.
        assertEquals(listOf("Vitamin D"), HealthLogic.dosesOn(listOf(vitD, iron), doses, "2026-12-04").map { it.med.name })
    }

    @Test fun adherenceCountsFullDaysSinceTheStart() {
        val today = LocalDate.parse("2026-12-08")
        // Vitamin D: 7 full days (1st–7th), taken on 5 of them (a skip and an extra time don't count).
        val doses = (1..5).map { DoseLog("2026-12-0$it", "d", "08:00", true) } +
            DoseLog("2026-12-06", "d", "08:00", false) + DoseLog("2026-12-07", "d", "09:00", true) + DoseLog("2026-12-08", "d", "08:00", true)
        assertEquals(71, HealthLogic.adherence(vitD, doses, today))
        // Iron: 5th–7th, two times a day = 6 scheduled, none taken.
        assertEquals(0, HealthLogic.adherence(iron, doses, today))
        assertEquals(null, HealthLogic.adherence(iron, doses, LocalDate.parse("2026-12-05"))) // started today: no full day yet
    }

    @Test fun streakCountsBackFromTodayOrYesterday() {
        val days = mapOf("2026-12-05" to setOf("s"), "2026-12-06" to setOf("s", "r"), "2026-12-07" to setOf("s"))
        assertEquals(3, HealthLogic.streak("s", days, LocalDate.parse("2026-12-07")))
        assertEquals(3, HealthLogic.streak("s", days, LocalDate.parse("2026-12-08"))) // today still open
        assertEquals(0, HealthLogic.streak("s", days, LocalDate.parse("2026-12-09")))
        assertEquals(0, HealthLogic.streak("r", days, LocalDate.parse("2026-12-08")))
        assertEquals(510, HealthLogic.minutes("08:30"))
    }

    @Test fun cycleAveragesRecentCyclesAndPredictsTheNext() {
        val starts = listOf("2026-09-01", "2026-09-30", "2026-10-29", "2026-11-28") // 29, 29, 30 days
        val c = HealthLogic.cycle(starts, LocalDate.parse("2026-12-03"))!!
        assertEquals(29, c.length)
        assertEquals(6, c.day)
        assertEquals(LocalDate.parse("2026-12-27"), c.nextStart)
        assertEquals("Follicular", c.phase)
        assertEquals(3, c.cycles)
        // One start only: assume 28 days. A 60-day gap (a missed log) isn't counted.
        assertEquals(28, HealthLogic.cycle(listOf("2026-12-01"), LocalDate.parse("2026-12-02"))!!.length)
        assertEquals(0, HealthLogic.cycle(listOf("2026-09-01", "2026-10-31"), LocalDate.parse("2026-11-02"))!!.cycles)
        assertEquals("Late", HealthLogic.cycle(listOf("2026-11-01"), LocalDate.parse("2026-12-02"))!!.phase)
        assertEquals(null, HealthLogic.cycle(emptyList(), LocalDate.parse("2026-12-02")))
    }

    @Test fun enteredSleepWinsOverHealthConnect() {
        val h = com.thehhr.form.data.HealthLog(
            recovery = mapOf("2026-12-05" to com.thehhr.form.data.RecoveryDay(sleepMin = 300, bedtime = "01:00", wake = "06:00"),
                "2026-12-06" to com.thehhr.form.data.RecoveryDay(sleepMin = 420)),
            manual = mapOf("2026-12-05" to com.thehhr.form.data.ManualDay(sleepMin = 440, bedtime = "23:40", wake = "07:00"),
                "2026-12-07" to com.thehhr.form.data.ManualDay(steps = 9000)),
        )
        assertEquals(HealthLogic.Night(440, "23:40", "07:00", true), HealthLogic.night(h, "2026-12-05"))
        assertEquals(HealthLogic.Night(420, null, null, false), HealthLogic.night(h, "2026-12-06"))
        assertEquals(null, HealthLogic.night(h, "2026-12-07")) // steps only: no sleep entered
        assertEquals(440, HealthLogic.sleepBetween("23:40", "07:00"))
        assertEquals(90, HealthLogic.sleepBetween("13:00", "14:30"))
        assertEquals(listOf("2026-12-05" to 7.3, "2026-12-06" to 7.0), com.thehhr.form.ui.HealthTrends.sleep(h).points)
    }

    @Test fun workoutHeartKeyIsTheLocalStartMinute() {
        // 2026-12-05 07:30:45 UTC
        val start = java.time.LocalDateTime.of(2026, 12, 5, 7, 30, 45).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        assertEquals("2026-12-05 07:30", HealthLogic.workoutKey(start, java.time.ZoneOffset.UTC))
        assertEquals("2026-12-05 11:30", HealthLogic.workoutKey(start, java.time.ZoneId.of("Asia/Yerevan"))) // UTC+4; seconds dropped
    }

    @Test fun weekdaySchedulesAsNeededStreaksAndSupply() {
        // Mon / Wed / Fri, from Mon 2026-11-30. 2026-12-02 is a Wednesday.
        val mwf = Medication("w", "Iron", times = listOf("08:00"), since = "2026-11-30", days = listOf(1, 3, 5), stock = 9, perDose = 1)
        val prn = Medication("p", "Ibuprofen", asNeeded = true, stock = 20)
        assertEquals(listOf("Iron"), HealthLogic.dosesOn(listOf(mwf, prn), emptyList(), "2026-12-02").map { it.med.name })
        assertEquals(emptyList<String>(), HealthLogic.dosesOn(listOf(mwf, prn), emptyList(), "2026-12-01").map { it.med.name }) // Tuesday
        // Taken Mon, Wed, Fri: a 3-day streak on Sat (Tue and Thu don't break it); adherence over the 7 days before Sun 12-06.
        val doses = listOf("2026-11-30", "2026-12-02", "2026-12-04").map { DoseLog(it, "w", "08:00", true) }
        assertEquals(3, HealthLogic.medStreak(mwf, doses, LocalDate.parse("2026-12-05")))
        assertEquals(100, HealthLogic.adherence(mwf, doses, LocalDate.parse("2026-12-06")))
        assertEquals(0, HealthLogic.medStreak(prn, doses, LocalDate.parse("2026-12-05")))
        // 9 left at 3 a week: 21 days. As-needed has no rate.
        assertEquals(21, HealthLogic.daysLeft(mwf))
        assertEquals(null, HealthLogic.daysLeft(prn))
        // Stock follows taken / not taken, never below zero.
        assertEquals(8, HealthLogic.stockAfter(mwf, wasTaken = false, nowTaken = true))
        assertEquals(10, HealthLogic.stockAfter(mwf, wasTaken = true, nowTaken = false))
        assertEquals(9, HealthLogic.stockAfter(mwf, wasTaken = true, nowTaken = true))
        assertEquals(0, HealthLogic.stockAfter(mwf.copy(stock = 0), wasTaken = false, nowTaken = true))
    }

    @Test fun goalPaceProjectsTheRecentTrend() {
        val d0 = LocalDate.parse("2026-11-10")
        val losing = listOf(80.0, 79.5, 79.0, 78.5).mapIndexed { i, w -> d0.plusDays(7L * i).toString() to w }
        val today = d0.plusDays(21)
        // -0.5 kg a week, 3.5 kg to go: 49 days.
        assertEquals(HealthLogic.GoalPace(false, true, today.plusDays(49)), HealthLogic.goalPace(losing, 75.0, today))
        assertEquals(HealthLogic.GoalPace(false, false, null), HealthLogic.goalPace(losing, 85.0, today)) // goal above, weight going down
        assertEquals(true, HealthLogic.goalPace(losing, 78.4, today)?.reached)
        assertEquals(null, HealthLogic.goalPace(losing.take(2), 75.0, d0.plusDays(7))) // two readings aren't a trend
        assertEquals(176.4, HealthLogic.weightIn("lb", 80.0), 0.001)
        assertEquals(80.0, HealthLogic.weightIn("kg", 80.04), 0.001)
    }

    private fun usualDays(date: LocalDate, sleep: Int, rhr: Int) =
        (1..14).associate { date.minusDays(it.toLong()).toString() to com.thehhr.form.data.RecoveryDay(sleepMin = sleep, restingHr = rhr) }

    @Test fun readinessComparesTheDayWithYourOwnTwoWeeks() {
        val day = LocalDate.parse("2026-12-10")
        val base = usualDays(day, 420, 55)
        val rough = com.thehhr.form.data.HealthLog(recovery = base + (day.toString() to com.thehhr.form.data.RecoveryDay(sleepMin = 330, restingHr = 61)))
        val r = HealthLogic.readiness(rough, emptyList(), day)!!
        assertEquals(-1, r.level)
        assertEquals(listOf("short sleep", "resting heart rate up 6"), r.reasons)
        val fresh = com.thehhr.form.data.HealthLog(recovery = base + (day.toString() to com.thehhr.form.data.RecoveryDay(sleepMin = 480, restingHr = 52)))
        assertEquals("Ready to train", HealthLogic.readiness(fresh, emptyList(), day)!!.label)
        // Too little history to compare with: no verdict.
        val young = com.thehhr.form.data.HealthLog(recovery = usualDays(day, 420, 55).entries.take(3).associate { it.toPair() } +
            (day.toString() to com.thehhr.form.data.RecoveryDay(sleepMin = 300)))
        assertEquals(null, HealthLogic.readiness(young, emptyList(), day))
    }

    @Test fun insightsNeedEnoughDaysOnBothSides() {
        val today = LocalDate.parse("2026-12-10")
        val d = (0 until 6).map { today.minusDays(it.toLong()).toString() }
        // Three long nights with good moods, three short nights with low ones.
        val recovery = d.mapIndexed { i, day -> day to com.thehhr.form.data.RecoveryDay(sleepMin = if (i < 3) 480 else 360) }.toMap()
        val checkins = d.mapIndexed { i, day -> day to com.thehhr.form.data.CheckIn(if (i < 3) 4 else 2, 3) }.toMap()
        val h = com.thehhr.form.data.HealthLog(recovery = recovery, checkins = checkins)
        assertEquals(listOf("Mood is higher after 7+ hours of sleep (4.0 vs 2.0 of 5)"), HealthLogic.insights(h, emptyList(), today))
        assertEquals(emptyList<String>(), HealthLogic.insights(h.copy(checkins = checkins.entries.take(4).associate { it.toPair() }), emptyList(), today))
    }

    @Test fun weekReportSumsTheLastSevenFullDays() {
        val today = LocalDate.parse("2026-12-10")
        val vitD = Medication("d", "Vitamin D", times = listOf("08:00"), since = "2026-11-01")
        val data = com.thehhr.form.data.VaultData(
            logs = listOf(com.thehhr.form.data.ProgressLog("a", "bench", "2026-12-08", sets = 4, sessionId = "1"),
                com.thehhr.form.data.ProgressLog("b", "row", "2026-12-08", sets = 3, sessionId = "1"),
                com.thehhr.form.data.ProgressLog("c", "squat", "2026-12-10", sets = 5, sessionId = "2")), // today: not counted
            health = com.thehhr.form.data.HealthLog(
                recovery = mapOf("2026-12-09" to com.thehhr.form.data.RecoveryDay(sleepMin = 420), "2026-12-08" to com.thehhr.form.data.RecoveryDay(sleepMin = 480)),
                medications = listOf(vitD), doses = (3..9).map { DoseLog("2026-12-0$it", "d", "08:00", it % 2 == 1) }),
        )
        val lines = HealthLogic.weekReport(data, mapOf("2026-12-09" to 8000L, "2026-12-08" to 6000L), today)
        assertEquals("Training: 1 session, 7 sets", lines[0])
        assertEquals("Sleep: 7h 30m a night (2 nights)", lines[1])
        assertEquals("Steps: 7,000 a day", lines[2])
        assertEquals("Medication: 57% of doses taken (4 of 7)", lines[3])
    }

    @Test fun fastsCountMinutesToTheirEndOrNow() {
        val done = com.thehhr.form.data.Fast("2026-12-05 20:00", "2026-12-06 12:10")
        val running = com.thehhr.form.data.Fast("2026-12-06 20:00")
        assertEquals(16 * 60 + 10, HealthLogic.fastMinutes(done, java.time.LocalDateTime.parse("2026-12-09T00:00")))
        assertEquals(12 * 60 + 40, HealthLogic.fastMinutes(running, java.time.LocalDateTime.parse("2026-12-07T08:40")))
        val h = com.thehhr.form.data.HealthLog(fasts = listOf(done, running))
        assertEquals(running, HealthLogic.ongoingFast(h))
        assertEquals(null, HealthLogic.ongoingFast(h.copy(fasts = listOf(done))))
        assertEquals(16, HealthLogic.fastGoal(h))
    }

    @Test fun coachHealthSummaryHasOnlyTheRangeAndOpenSymptoms() {
        val h = com.thehhr.form.data.HealthLog(
            recovery = mapOf("2026-12-05" to com.thehhr.form.data.RecoveryDay(sleepMin = 450), "2026-12-01" to com.thehhr.form.data.RecoveryDay(sleepMin = 300)),
            checkins = mapOf("2026-12-06" to com.thehhr.form.data.CheckIn(4, 3)),
            symptoms = listOf(com.thehhr.form.data.Symptom("a", "2026-12-04", "Knee", 2, note = "after squats"),
                com.thehhr.form.data.Symptom("b", "2026-11-01", "Back", 1, resolved = true)),
        )
        val j = com.thehhr.form.data.AiParse.healthSummary(h, LocalDate.parse("2026-12-04"), LocalDate.parse("2026-12-10"))!!
        assertEquals(1, j.getJSONArray("sleep").length())
        assertEquals(7.5, j.getJSONArray("sleep").getJSONObject(0).getDouble("hours"), 0.001)
        assertEquals(4, j.getJSONArray("checkins").getJSONObject(0).getInt("mood"))
        assertEquals("Knee", j.getJSONArray("symptoms").getJSONObject(0).getString("area"))
        assertEquals(1, j.getJSONArray("symptoms").length()) // resolved ones stay out
        assertEquals(null, com.thehhr.form.data.AiParse.healthSummary(com.thehhr.form.data.HealthLog(), LocalDate.parse("2026-12-04"), LocalDate.parse("2026-12-10")))
    }
}
