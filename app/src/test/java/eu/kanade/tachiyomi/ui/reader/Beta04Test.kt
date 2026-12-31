package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.source.komga.KomgaSeriesDto
import eu.kanade.tachiyomi.source.komga.KomgaSeriesPageDto
import eu.kanade.tachiyomi.source.komga.ShelfSnapshot
import eu.kanade.tachiyomi.ui.reader.epub.nextProgressTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class Beta04Test {
    private val first = KomgaSeriesPageDto(listOf(KomgaSeriesDto("a", "m")), 2, 2, 0, false)
    private val second = first.copy(content = listOf(KomgaSeriesDto("b", "e")), number = 1, last = true)

    @Test
    fun twoLibraries() {
        val snapshot = ShelfSnapshot()
        snapshot.append(1, first, true)
        snapshot.append(2, second, false)
        assertEquals(setOf("m", "e"), snapshot.memberships.values.toSet())
    }

    @Test
    fun rejectInconsistentPages() {
        for (bad in listOf(
            second.copy(number = 0),
            second.copy(totalElements = 3),
            second.copy(last = false),
            second.copy(content = first.content),
            second.copy(content = emptyList()),
            second.copy(totalPages = 3),
        )) {
            val snapshot = ShelfSnapshot()
            snapshot.append(1, first, true)
            assertThrows(IllegalArgumentException::class.java) { snapshot.append(2, bad, false) }
        }
    }

    @Test
    fun requireEvidenceForEmptyShelf() {
        val empty = KomgaSeriesPageDto(emptyList())
        assertThrows(IllegalArgumentException::class.java) { ShelfSnapshot().append(1, empty, false) }
        ShelfSnapshot().append(1, empty.copy(totalElements = 0), false)
    }

    @Test
    fun sameTickAndClockRollback() {
        assertEquals(101L, nextProgressTime(100, 100))
        assertEquals(102L, nextProgressTime(80, 101))
        assertEquals(200L, nextProgressTime(200, 102))
    }
}
