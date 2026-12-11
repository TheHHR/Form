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

    /** How ready the body looks for training on a date: [level] 1 ready, 0 steady, -1 take it easy; [reasons] say why. */
    data class Readiness(val level: Int, val label: String, val reasons: List<String>)

    /**
     * An estimate, not a measurement: last night's sleep and the day's resting heart rate against your own previous two
     * weeks, and a hard session the day before. Needs 5 earlier nights (or readings) to compare with; else null.
     */
    fun readiness(h: HealthLog, logs: List<ProgressLog>, date: java.time.LocalDate): Readiness? {
        val before = (1..14).map { date.minusDays(it.toLong()).toString() }
        val sleepBase = before.mapNotNull { night(h, it)?.minutes }
        val rhrBase = before.mapNotNull { restingHr(h, it)?.first }
        val sleep = night(h, date.toString())?.minutes?.takeIf { sleepBase.size >= 5 }
        val rhr = restingHr(h, date.toString())?.first?.takeIf { rhrBase.size >= 5 }
        if (sleep == null && rhr == null) return null
        var score = 0.0
        val reasons = mutableListOf<String>()
        if (sleep != null) {
            val d = sleep - sleepBase.average()
            if (sleep < 6 * 60 || d <= -60) { score -= 1; reasons += "short sleep" }
            else if (sleep >= 7 * 60 && d >= 20) { score += 1; reasons += "good sleep" }
        }
        if (rhr != null) {
            val d = rhr - rhrBase.average()
            if (d >= 5) { score -= 1; reasons += "resting heart rate up ${Math.round(d)}" }
            else if (d <= -2) { score += 0.5; reasons += "resting heart rate down" }
        }
        val yesterday = date.minusDays(1).toString()
        if (logs.filter { it.date == yesterday }.sumOf { if (it.timed) it.intervals ?: 0 else it.sets ?: 0 } >= 25) { score -= 0.5; reasons += "hard session yesterday" }
        val level = when { score >= 1 -> 1; score <= -1 -> -1; else -> 0 }
        return Readiness(level, when (level) { 1 -> "Ready to train"; -1 -> "Take it easy"; else -> "Steady" }, reasons)
    }

    /**
     * Patterns in the last [days] of check-ins: mood and energy after 7+ hours of sleep against less, and mood on training
     * days against rest days. Each needs 3 days on both sides and a 0.3 gap on the 1–5 scale to be worth saying.
     */
    fun insights(h: HealthLog, logs: List<ProgressLog>, today: java.time.LocalDate, days: Int = 60): List<String> {
        val dates = (0 until days).map { today.minusDays(it.toLong()).toString() }
        val checks = dates.mapNotNull { d -> h.checkins[d]?.let { d to it } }
        fun f(x: Double) = "%.1f".format(java.util.Locale.ENGLISH, x)
        val out = mutableListOf<String>()
        fun compare(a: List<Int>, b: List<Int>, more: String, less: String) {
            if (a.size < 3 || b.size < 3) return
            val x = a.average(); val y = b.average()
            if (kotlin.math.abs(x - y) >= 0.3) out += (if (x > y) more else less) + " (${f(x)} vs ${f(y)} of 5)"
        }
        val slept = checks.mapNotNull { (d, c) -> night(h, d)?.minutes?.let { it to c } }
        val long = slept.filter { it.first >= 7 * 60 }.map { it.second }
        val short = slept.filter { it.first < 7 * 60 }.map { it.second }
        compare(long.map { it.mood }, short.map { it.mood }, "Mood is higher after 7+ hours of sleep", "Mood is lower after 7+ hours of sleep")
        compare(long.map { it.energy }, short.map { it.energy }, "Energy is higher after 7+ hours of sleep", "Energy is lower after 7+ hours of sleep")
        val trained = logs.map { it.date }.toSet()
        compare(checks.filter { it.first in trained }.map { it.second.mood }, checks.filter { it.first !in trained }.map { it.second.mood },
            "Mood is higher on training days", "Mood is higher on rest days")
        return out
    }

    /** A short training note for a cycle phase (general guidance, not medical advice). */
    fun cycleHint(phase: String): String = when (phase) {
        "Period" -> "Energy can dip; lighter sessions are fine"
        "Follicular" -> "Often a good time to push heavier lifts"
        "Fertile window" -> "Strength often peaks; warm up joints well"
        "Luteal" -> "Recovery can take longer; keep the volume steady"
        else -> "Log the period when it starts"
    }

    /**
     * The last 7 full days (ending yesterday) as plain lines to read or share: training, sleep, steps, resting heart rate,
     * mood, doses, habits, weight and blood pressure. A line is left out when there's nothing to say. [steps] by date
     * (Health Connect's, with hand entries applied).
     */
    fun weekReport(d: VaultData, steps: Map<String, Long>, today: java.time.LocalDate): List<String> {
        val h = d.health
        val days = (1..7).map { today.minusDays(it.toLong()).toString() }.reversed()
        val out = mutableListOf<String>()
        val logs = d.logs.filter { it.date in days }
        if (logs.isNotEmpty()) {
            val sessions = logs.map { it.sessionId ?: it.date }.distinct().size
            out += "Training: $sessions session${if (sessions == 1) "" else "s"}, ${logs.sumOf { if (it.timed) it.intervals ?: 0 else it.sets ?: 0 }} sets"
        }
        val nights = days.mapNotNull { night(h, it)?.minutes }
        if (nights.isNotEmpty()) out += "Sleep: ${durationText(Math.round(nights.average()).toInt())} a night (${nights.size} night${if (nights.size == 1) "" else "s"})"
        val st = days.mapNotNull { day -> h.manual[day]?.steps?.toLong() ?: steps[day] }
        if (st.isNotEmpty()) out += "Steps: ${"%,d".format(java.util.Locale.ENGLISH, Math.round(st.average()))} a day"
        val rhr = days.mapNotNull { restingHr(h, it)?.first }
        if (rhr.isNotEmpty()) out += "Resting heart rate: ${Math.round(rhr.average())} bpm"
        val moods = days.mapNotNull { h.checkins[it] }
        if (moods.isNotEmpty()) out += "Mood: ${"%.1f".format(java.util.Locale.ENGLISH, moods.map { it.mood }.average())} of 5 · energy ${"%.1f".format(java.util.Locale.ENGLISH, moods.map { it.energy }.average())}"
        val scheduled = days.sumOf { day -> dosesOn(h.medications, h.doses, day).size }
        if (scheduled > 0) {
            val taken = days.sumOf { day -> dosesOn(h.medications, h.doses, day).count { it.log?.taken == true } }
            out += "Medication: ${Math.round(100.0 * taken / scheduled)}% of doses taken ($taken of $scheduled)"
        }
        if (h.habits.isNotEmpty()) {
            val done = days.sumOf { day -> h.habitDays[day].orEmpty().count { id -> h.habits.any { it.id == id } } }
            out += "Habits: $done of ${h.habits.size * 7} done"
        }
        val weights = days.mapNotNull { h.body[it]?.weight }
        if (weights.size >= 2) out += "Weight: ${weights.first()} → ${weights.last()} ${d.prefs.units.weight}"
        else if (weights.size == 1) out += "Weight: ${weights.first()} ${d.prefs.units.weight}"
        val bp = days.mapNotNull { h.bloodPressure[it] }
        if (bp.isNotEmpty()) out += "Blood pressure: ${Math.round(bp.map { it.systolic }.average())}/${Math.round(bp.map { it.diastolic }.average())} mmHg on average"
        val open = h.symptoms.filter { !it.resolved }
        if (open.isNotEmpty()) out += "Open symptoms: " + open.joinToString(", ") { "${it.area} (${SEVERITY[it.severity - 1].lowercase()})" }
        return out
    }

    /** "7h 20m". */
    fun durationText(min: Int) = "${min / 60}h ${"%02d".format(min % 60)}m"

    /** The running fast, if any (the last one, with no end). */
    fun ongoingFast(h: HealthLog): Fast? = h.fasts.lastOrNull()?.takeIf { it.end == null }

    fun fastGoal(h: HealthLog) = h.fastGoalH ?: 16

    private val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    fun stampOf(t: java.time.LocalDateTime): String = t.format(stamp)
    fun timeOf(s: String): java.time.LocalDateTime = java.time.LocalDateTime.parse(s, stamp)

    /** Minutes fasted: to its end, or to [now] while it runs. */
    fun fastMinutes(f: Fast, now: java.time.LocalDateTime): Int =
        java.time.Duration.between(timeOf(f.start), f.end?.let(::timeOf) ?: now).toMinutes().toInt().coerceAtLeast(0)

    /** "08:30" -> 510 (minutes after midnight). */
    fun minutes(hhmm: String): Int = hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt()

    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val ENERGY = listOf("Drained", "Low", "Okay", "Good", "High")
    val SEVERITY = listOf("Mild", "Moderate", "Severe")
}
