package dev.rahmanfaizur.dotline.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class StepDayTest {
    @Test fun firstReadingStartsAtZero() {
        assertEquals(0, StepDay.update(10, 5000, null).first)
    }

    @Test fun countsUpWithinADay() {
        val (_, note) = StepDay.update(10, 5000, null)
        assertEquals(1200, StepDay.update(10, 6200, note).first)
    }

    @Test fun newDayStartsFromLastReading() {
        val note = StepNote(day = 10, base = 4000, last = 9000)
        assertEquals(300, StepDay.update(11, 9300, note).first)
    }

    @Test fun restartTodayKeepsTodaysSteps() {
        val note = StepNote(day = 10, base = 4000, last = 7000) // 3000 today, then a restart
        val (steps, next) = StepDay.update(10, 150, note)
        assertEquals(3150, steps)
        assertEquals(3250, StepDay.update(10, 250, next).first)
    }

    @Test fun restartOvernightStartsFresh() {
        assertEquals(400, StepDay.update(11, 400, StepNote(10, 4000, 9000)).first)
    }
}
