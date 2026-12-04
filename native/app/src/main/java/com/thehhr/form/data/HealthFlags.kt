package com.thehhr.form.data

import java.time.LocalDate

/**
 * Flags a value only when it sits outside the user's own recent range, not a fixed medical range.
 * Needs at least [MIN_DAYS] earlier readings; with fewer there is nothing to compare against.
 */
object HealthFlags {
    const val MIN_DAYS = 7
    const val WINDOW_DAYS = 30

    /** The value is more than [margin] of the baseline's spread away from the baseline's median. */
    fun outOfRange(value: Double, history: List<Double>, margin: Double = 2.0): Boolean {
        if (history.size < MIN_DAYS) return false
        val sorted = history.sorted()
        val median = sorted[sorted.size / 2]
        val mad = history.map { kotlin.math.abs(it - median) }.sorted().let { it[it.size / 2] }
        // A flat history (mad 0) still needs a real gap, so use at least 1 unit of spread.
        return kotlin.math.abs(value - median) > margin * kotlin.math.max(mad, 1.0)
    }

    /** Readings from the [WINDOW_DAYS] days before [date], excluding [date] itself. */
    fun window(byDate: Map<String, Double>, date: LocalDate): List<Double> {
        val start = date.minusDays(WINDOW_DAYS.toLong())
        return byDate.filter { (d, _) ->
            val parsed = runCatching { LocalDate.parse(d) }.getOrNull() ?: return@filter false
            parsed.isBefore(date) && !parsed.isBefore(start)
        }.values.toList()
    }
}
