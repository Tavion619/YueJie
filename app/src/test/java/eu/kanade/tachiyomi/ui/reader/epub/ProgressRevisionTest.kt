package eu.kanade.tachiyomi.ui.reader.epub

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProgressRevisionTest {
    private val stamp = "2026-01-10T01:00:00Z"

    @Test
    fun sparseIndexProgressIsContinuousAndClamped() {
        org.junit.jupiter.api.Assertions.assertEquals(0.125, betweenPositions(0.25, 0.0, 1.0, 0.0, 0.5))
        org.junit.jupiter.api.Assertions.assertEquals(0.5, betweenPositions(1.2, 0.0, 1.0, 0.0, 0.5))
        org.junit.jupiter.api.Assertions.assertEquals(0.5, betweenPositions(0.2, 0.2, 0.2, 0.5, 0.6))
    }

    @Test
    fun equivalentFormatsDoNotConflict() {
        assertTrue(sameRevision(stamp, "2026-01-10T09:00:00.000+08:00"))
        assertFalse(sameRevision(stamp, "2026-01-10T01:00:00.000001Z"))
    }

    @Test
    fun pendingEditsSurviveReopenRegardlessOfClockSkew() {
        for (newer in listOf(true, false)) {
            assertTrue(requiresChoice(true, stamp, "2026-01-11T01:00:00Z", newer, true))
            assertTrue(requiresChoice(true, null, stamp, newer, true))
        }
    }

    @Test
    fun untouchedDeviceMayResumeButActiveReadingIsProtected() {
        assertFalse(requiresChoice(false, null, stamp, true, true))
        assertTrue(requiresChoice(false, null, stamp, true, false))
        assertFalse(requiresChoice(true, stamp, stamp, false, false))
    }
}
