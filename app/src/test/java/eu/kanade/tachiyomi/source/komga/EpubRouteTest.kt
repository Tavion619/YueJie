package eu.kanade.tachiyomi.source.komga

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EpubRouteTest {
    private fun route(
        profile: String?,
        type: String? = null,
        pages: Int = 0,
        compatible: Boolean = false,
        name: String = "book",
    ) =
        KomgaBookDto(
            id = "Ab-23_2",
            name = name,
            media = KomgaBookMediaDto(
                mediaProfile = profile,
                mediaType = type,
                pagesCount = pages,
                epubDivinaCompatible = compatible,
            ),
        ).readerPath()

    @Test
    fun mangaUrlsAreUnchanged() {
        listOf("DIVINA", "PDF", "CBZ", null).forEach { assertEquals("/api/v1/books/Ab-23_2", route(it)) }
    }

    @Test
    fun textBooksUsePublicationReader() {
        assertTrue(isKomgaEpub(route("epub")))
        assertTrue(isKomgaEpub(route(null, "application/epub+zip")))
        assertTrue(isKomgaEpub(route(null, name = "中文.EPUB")))
        assertTrue(isKomgaEpub(route("EPUB", pages = 70)))
    }

    @Test
    fun imageBooksRequireActualPages() {
        assertFalse(isKomgaEpub(route("EPUB", pages = 24, compatible = true)))
        assertTrue(isKomgaEpub(route("EPUB", compatible = true)))
    }

    @Test
    fun externalAndInvalidRoutesAreRejected() {
        assertFalse(isKomgaEpub("https://example.org/api/v1/books/1#yuejie-epub"))
        assertFalse(isKomgaEpub("/api/v1/books/../#yuejie-epub"))
        assertFalse(isKomgaEpub("/api/v1/books/#yuejie-epub"))
        assertEquals(route("CBZ"), route("EPUB").substringBefore('#'))
    }
}
