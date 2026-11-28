package dev.rahmanfaizur.dotline.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTimeTest {
    private val min = 60_000L

    @Test fun addsOpenToClose() {
        val e = listOf(AppEvent("a", true, 10 * min), AppEvent("a", false, 40 * min), AppEvent("b", true, 50 * min), AppEvent("b", false, 55 * min))
        val st = ScreenTimeMath.of(e, 0, 60 * min)
        assertEquals(35 * min, st.totalMs)
        assertEquals(listOf("a" to 30 * min, "b" to 5 * min), st.top)
    }

    @Test fun openAtMidnightCountsFromStart() {
        val st = ScreenTimeMath.of(listOf(AppEvent("a", false, 5 * min)), 0, 60 * min)
        assertEquals(5 * min, st.totalMs)
    }

    @Test fun stillOpenCountsToNow() {
        val st = ScreenTimeMath.of(listOf(AppEvent("a", true, 50 * min)), 0, 60 * min)
        assertEquals(10 * min, st.totalMs)
    }

    @Test fun switchingWithoutPauseSplitsTime() {
        val e = listOf(AppEvent("a", true, 0), AppEvent("b", true, 20 * min), AppEvent("b", false, 30 * min))
        val st = ScreenTimeMath.of(e, 0, 60 * min)
        assertEquals(listOf("a" to 20 * min, "b" to 10 * min), st.top)
    }

    @Test fun skipsTheLauncher() {
        val e = listOf(AppEvent("home", true, 0), AppEvent("home", false, 30 * min), AppEvent("a", true, 30 * min), AppEvent("a", false, 40 * min))
        assertEquals(10 * min, ScreenTimeMath.of(e, 0, 60 * min, skip = setOf("home")).totalMs)
    }

    @Test fun formats() {
        assertEquals("2:14", ScreenTimeMath.short(134 * min))
        assertEquals("45m", ScreenTimeMath.short(45 * min))
        assertEquals("<1m", ScreenTimeMath.short(20_000))
        assertEquals("0m", ScreenTimeMath.short(0))
    }
}
