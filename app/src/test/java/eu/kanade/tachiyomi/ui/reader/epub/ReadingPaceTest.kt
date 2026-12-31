package eu.kanade.tachiyomi.ui.reader.epub

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReadingPaceTest {
    @Test
    fun learnsFromCompleteScreensOnly() {
        val pace = ReadingPace()
        for (i in 0..6) pace.observe("a", i / 2.0, i * 5000L)
        assertEquals(" · 约 2 分钟（按本次阅读速度）", pace.estimate(12, "屏"))
        assertEquals("", pace.estimate(0, "屏"))
    }

    @Test
    fun excludesJumpsIdleReverseAndBackground() {
        val pace = ReadingPace()
        pace.observe("a", 1.0, 0)
        pace.observe("a", 9.0, 20000)
        pace.observe("a", 8.0, 40000)
        pace.observe("b", 9.0, 60000)
        pace.observe("b", 10.0, 300000)
        pace.pause()
        pace.observe("b", 11.0, 320000)
        pace.observe("b", 12.0, 321000)
        assertEquals(" · 约 6 分钟（按每页 30 秒）", pace.estimate(12, "页"))
    }
}
