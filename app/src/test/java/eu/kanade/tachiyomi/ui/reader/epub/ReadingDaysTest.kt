package eu.kanade.tachiyomi.ui.reader.epub

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId

class ReadingDaysTest {
    @org.junit.jupiter.api.Test
    fun foldingSkipsOnlyDescendants() {
        val levels = listOf(0, 1, 2, 1, 0, 1, 0)
        org.junit.jupiter.api.Assertions.assertEquals(listOf(0, 4, 6), visibleSections(levels, setOf(0, 1, 4)))
        org.junit.jupiter.api.Assertions.assertEquals(listOf(0, 1, 3, 4, 5, 6), visibleSections(levels, setOf(1)))
    }

    @org.junit.jupiter.api.Test
    fun veryDeepOutlineIsIterative() {
        val levels = (0..20000).toList() + 0
        org.junit.jupiter.api.Assertions.assertEquals(listOf(0, 20001), visibleSections(levels, setOf(0)))
    }

    @Test
    fun splitAtLocalMidnight() {
        val zone = ZoneId.of("Asia/Shanghai")
        val end = Instant.parse("2026-12-29T16:01:00Z")
        val expected = mapOf("day.2026-12-29" to 120000L, "day.2026-12-30" to 60000L)
        assertEquals(expected, splitReadingDays(180000, end, zone))
        assertEquals(emptyMap<String, Long>(), splitReadingDays(0, end, zone))
    }

    @Test
    fun daylightSavingDay() {
        val end = Instant.parse("2026-03-09T04:00:00Z")
        val span = 23 * 3600000L
        assertEquals(mapOf("day.2026-03-08" to span), splitReadingDays(span, end, ZoneId.of("America/New_York")))
    }
}
