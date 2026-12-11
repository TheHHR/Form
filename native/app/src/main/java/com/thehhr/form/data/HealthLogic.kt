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

    /** "08:30" -> 510 (minutes after midnight). */
    fun minutes(hhmm: String): Int = hhmm.substringBefore(':').toInt() * 60 + hhmm.substringAfter(':').toInt()

    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val ENERGY = listOf("Drained", "Low", "Okay", "Good", "High")
    val SEVERITY = listOf("Mild", "Moderate", "Severe")
}
