package com.thehhr.form

import com.thehhr.form.data.HealthLogic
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
}
