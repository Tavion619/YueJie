package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.ui.reader.epub.sectionIndex
import eu.kanade.tachiyomi.ui.reader.epub.sectionLabel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SectionLabelTest {
    private val links = listOf("开端" to "a#one", "归途" to "a#two", "终点" to "b")
    private fun index(path: String?) = sectionIndex(links, path) { it.substringBefore('#').trimStart('/') }

    @Test
    fun anchorsInSameFile() {
        assertEquals(1, index("a#two"))
        assertEquals(1, index("/a#two"))
        assertEquals(2, index("b#end"))
    }

    @Test
    fun unknownDoesNotInventFirstChapter() {
        assertEquals(-1, index(null))
        assertEquals(-1, index("a"))
        assertEquals(-1, index("missing"))
    }

    @Test
    fun noDoubleNumber() {
        assertEquals("第2章 归途", sectionLabel("第2章", " 归途 "))
        assertEquals("第十二章 归途", sectionLabel("第14章", "第十二章 归途"))
        assertEquals("第2章", sectionLabel("第2章", ""))
        assertEquals("Chapter 3 Dawn", sectionLabel("Chapter 5", "Chapter 3 Dawn"))
    }
}
