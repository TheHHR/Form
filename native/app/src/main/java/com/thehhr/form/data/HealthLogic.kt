package com.thehhr.form.data

/** Pure health rules used by the Health screen (tested in HealthLogicTest). */
object HealthLogic {
    /** Blood pressure category, after the 2017 ACC/AHA ranges. level: 0 normal, 1 elevated or low, 2 high, 3 seek care now. */
    data class BpCategory(val label: String, val level: Int)

    fun bpCategory(systolic: Int, diastolic: Int): BpCategory = when {
        systolic > 180 || diastolic > 120 -> BpCategory("Hypertensive crisis", 3)
        systolic >= 140 || diastolic >= 90 -> BpCategory("High, stage 2", 2)
        systolic >= 130 || diastolic >= 80 -> BpCategory("High, stage 1", 2)
        systolic < 90 || diastolic < 60 -> BpCategory("Low", 1)
        systolic >= 120 -> BpCategory("Elevated", 1)
        else -> BpCategory("Normal", 0)
    }

    /** One scheduled dose on a date, with what was logged for it (null: not yet). */
    data class Dose(val med: Medication, val time: String, val log: DoseLog?)

    /** Whether [m] is scheduled on [date]: started by then, on one of its days, and not as-needed. */
    fun scheduledOn(m: Medication, date: String): Boolean = !m.asNeeded && (m.since == null || m.since <= date) &&
        (m.days == null || java.time.LocalDate.parse(date).dayOfWeek.value % 7 in m.days)

    /** [date]'s doses in time order, for medications scheduled that day (as-needed ones have none). */
    fun dosesOn(meds: List<Medication>, doses: List<DoseLog>, date: String): List<Dose> =
        meds.filter { m -> scheduledOn(m, date) }
            .flatMap { m -> m.times.map { t -> Dose(m, t, doses.lastOrNull { it.date == date && it.medId == m.id && it.time == t }) } }
            .sortedWith(compareBy({ it.time }, { it.med.name.lowercase() }))

    /** Share of scheduled doses taken over the [days] full days before [today] (from its start date); null with none scheduled. */
    fun adherence(m: Medication, doses: List<DoseLog>, today: java.time.LocalDate, days: Int = 7): Int? {
        val window = (1..days).map { today.minusDays(it.toLong()).toString() }.filter { scheduledOn(m, it) }
        val scheduled = window.size * m.times.size
        if (scheduled == 0) return null
        val taken = doses.count { it.medId == m.id && it.taken && it.date in window && it.time in m.times }
        return Math.round(100.0 * taken / scheduled).toInt()
    }

    /**
     * Scheduled days in a row with every dose of [m] taken, ending today (or yesterday, while today's doses are still
     * open). Days it isn't scheduled are skipped, not counted as misses.
     */
    fun medStreak(m: Medication, doses: List<DoseLog>, today: java.time.LocalDate): Int {
        if (m.asNeeded || m.times.isEmpty()) return 0
        fun allTaken(d: String) = m.times.all { t -> doses.any { it.date == d && it.medId == m.id && it.time == t && it.taken } }
        var d = if (allTaken(today.toString())) today else today.minusDays(1)
        var n = 0
        for (i in 0 until 400) {
            val key = d.toString()
            if (m.since != null && key < m.since) break
            if (scheduledOn(m, key)) { if (allTaken(key)) n++ else break }
            d = d.minusDays(1)
        }
        return n
    }

    /** Whole days of supply left from [m]'s stock at its schedule (as-needed and untracked: null). */
    fun daysLeft(m: Medication): Int? {
        val stock = m.stock ?: return null
        if (m.asNeeded || m.times.isEmpty()) return null
        val perDay = m.times.size * m.perDose * (m.days?.size ?: 7) / 7.0
        return if (perDay > 0) (stock / perDay).toInt() else null
    }

    /** [m]'s stock after a dose changes from [wasTaken] to [nowTaken] (taken uses [Medication.perDose]; an undo puts it back). */
    fun stockAfter(m: Medication, wasTaken: Boolean, nowTaken: Boolean): Int? = m.stock?.let { s ->
        (s + (if (wasTaken) m.perDose else 0) - (if (nowTaken) m.perDose else 0)).coerceAtLeast(0)
    }

    /** Days in a row the habit was done, ending today (or yesterday, while today is still open). */
    fun streak(id: String, habitDays: Map<String, Set<String>>, today: java.time.LocalDate): Int {
        var d = if (id in habitDays[today.toString()].orEmpty()) today else today.minusDays(1)
        var n = 0
        while (id in habitDays[d.toString()].orEmpty()) { n++; d = d.minusDays(1) }
        return n
    }

    /**
     * Where a cycle stands on [today]: day of cycle, its expected length (the mean of the last six cycles between 21 and 45
     * days, else 28), the next expected start (in the past when late) and a phase estimate. Null with no start logged.
     */
    data class CycleInfo(val day: Int, val length: Int, val nextStart: java.time.LocalDate, val phase: String, val cycles: Int)

    fun cycle(starts: List<String>, today: java.time.LocalDate): CycleInfo? {
        val s = starts.mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }.filter { !it.isAfter(today) }.distinct().sorted()
        val last = s.lastOrNull() ?: return null
        val gaps = s.zipWithNext { a, b -> java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt() }.filter { it in 21..45 }.takeLast(6)
        val length = if (gaps.isEmpty()) 28 else Math.round(gaps.average()).toInt()
        val day = java.time.temporal.ChronoUnit.DAYS.between(last, today).toInt() + 1
        val ovulation = length - 14
        val phase = when {
            day <= 5 -> "Period"
            day < ovulation - 1 -> "Follicular"
            day <= ovulation + 1 -> "Fertile window"
            day <= length -> "Luteal"
            else -> "Late"
        }
        return CycleInfo(day, length, last.plusDays(length.toLong()), phase, gaps.size)
    }

    /** One night's sleep as shown: entered by hand if it was, else Health Connect's. Keyed by the wake-up date. */
    data class Night(val minutes: Int, val bedtime: String?, val wake: String?, val entered: Boolean)

    fun night(h: HealthLog, date: String): Night? {
        h.manual[date]?.takeIf { it.sleepMin != null }?.let { return Night(it.sleepMin!!, it.bedtime, it.wake, true) }
        val r = h.recovery[date]?.takeIf { it.sleepMin != null } ?: return null
        return Night(r.sleepMin!!, r.bedtime, r.wake, false)
    }

    /** The day's resting heart rate as shown, and whether it was entered by hand (else Health Connect's). */
    fun restingHr(h: HealthLog, date: String): Pair<Int, Boolean>? =
        h.manual[date]?.restingHr?.let { it to true } ?: h.recovery[date]?.restingHr?.let { it to false }

    /** Minutes asleep from bedtime to wake ("23:40" to "07:00" is 440): crosses midnight when wake is earlier. */
    fun sleepBetween(bed: String, wake: String): Int = (minutes(wake) - minutes(bed) + 24 * 60) % (24 * 60)

    /** health.md's key for a workout's heart rate: its start, local time, "yyyy-MM-dd HH:mm". */
    fun workoutKey(startMs: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        java.time.Instant.ofEpochMilli(startMs).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

    fun stepGoal(h: HealthLog) = h.stepGoal ?: 8000
    fun sleepGoal(h: HealthLog) = h.sleepGoalMin ?: 8 * 60

    /** Where a measurement stands against its goal: reached, heading there (with an estimated date) or moving away. */
    data class GoalPace(val reached: Boolean, val towards: Boolean, val eta: java.time.LocalDate?)

    /**
     * The trend of the last 4 weeks of [points] (a least-squares line) against [goal]. Needs 3 or more readings over at
     * least a week, except "reached" (the latest is within [near]). The date is capped at two years out.
     */
    fun goalPace(points: List<Pair<String, Double>>, goal: Double, today: java.time.LocalDate, near: Double = 0.25): GoalPace? {
        val recent = points.filter { java.time.LocalDate.parse(it.first) >= today.minusDays(28) }
        val last = recent.lastOrNull()?.second ?: return null
        if (kotlin.math.abs(last - goal) < near) return GoalPace(reached = true, towards = true, eta = null)
        if (recent.size < 3) return null
        val xs = recent.map { java.time.LocalDate.parse(it.first).toEpochDay().toDouble() }
        val ys = recent.map { it.second }
        if (xs.last() - xs.first() < 7) return null
        val mx = xs.average(); val my = ys.average()
        val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.indices.sumOf { (xs[it] - mx) * (xs[it] - mx) }
        if ((goal - last) * slope <= 0 || kotlin.math.abs(slope) < 1e-3) return GoalPace(reached = false, towards = false, eta = null)
        val days = Math.round((goal - last) / slope).coerceIn(1, 730)
        return GoalPace(reached = false, towards = true, eta = today.plusDays(days))
    }

    /** A Health Connect weight (always kg) in the profile's unit, to one decimal. */
    fun weightIn(unit: String, kg: Double) = Math.round((if (unit == "lb") kg * 2.20462 else kg) * 10) / 10.0

    /** "08:30" -> 510 (minutes after midnight). */
    fun minutes(hhmm: String): Int = hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt()

    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val ENERGY = listOf("Drained", "Low", "Okay", "Good", "High")
    val SEVERITY = listOf("Mild", "Moderate", "Severe")
}
