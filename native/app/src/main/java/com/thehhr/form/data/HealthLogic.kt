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

    /** [date]'s doses in time order, for medications already started by then. */
    fun dosesOn(meds: List<Medication>, doses: List<DoseLog>, date: String): List<Dose> =
        meds.filter { m -> m.since == null || m.since <= date }
            .flatMap { m -> m.times.map { t -> Dose(m, t, doses.lastOrNull { it.date == date && it.medId == m.id && it.time == t }) } }
            .sortedWith(compareBy({ it.time }, { it.med.name.lowercase() }))

    /** Share of scheduled doses taken over the [days] full days before [today] (from its start date); null with none scheduled. */
    fun adherence(m: Medication, doses: List<DoseLog>, today: java.time.LocalDate, days: Int = 7): Int? {
        val window = (1..days).map { today.minusDays(it.toLong()).toString() }.filter { m.since == null || it >= m.since }
        val scheduled = window.size * m.times.size
        if (scheduled == 0) return null
        val taken = doses.count { it.medId == m.id && it.taken && it.date in window && it.time in m.times }
        return Math.round(100.0 * taken / scheduled).toInt()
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

    /** "08:30" -> 510 (minutes after midnight). */
    fun minutes(hhmm: String): Int = hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt()

    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val ENERGY = listOf("Drained", "Low", "Okay", "Good", "High")
    val SEVERITY = listOf("Mild", "Moderate", "Severe")
}
