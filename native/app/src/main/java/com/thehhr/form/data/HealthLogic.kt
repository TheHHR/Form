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

    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val ENERGY = listOf("Drained", "Low", "Okay", "Good", "High")
    val SEVERITY = listOf("Mild", "Moderate", "Severe")
}
