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
}
