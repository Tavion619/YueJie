package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

class ChapterReadingOrderTest {
    private val manga = Manga.create().copy(url = "/api/v1/series/AB_12-3")
    private val volumes = listOf("013-024", "025-036", "037-048").mapIndexed { i, title ->
        Chapter.create().copy(id = 100L - i, sourceOrder = i.toLong(), name = title, chapterNumber = 3.0 - i)
    }
    private val input = listOf(volumes[1], volumes[2], volumes[0])

    @Test
    fun rereadWinsOverUnfinishedChapter() {
        val reread = volumes[1].copy(read = true, lastPageRead = 14)
        val list = listOf(volumes[0].copy(lastPageRead = 98), reread, volumes[2])
        list.resumeFromHistory(manga, reread.id) shouldBe reread
        list.reversed().resumeFromHistory(manga, reread.id) shouldBe reread
    }

    @Test
    fun firstPageAndFinishedBooksKeepLastVisit() {
        val all = input.map { it.copy(read = true) }
        all.resumeFromHistory(manga, all.last().id) shouldBe all.last()
        input.resumeFromHistory(manga, volumes.last().id) shouldBe volumes.last()
    }

    @Test
    fun missingHistoryUsesReadingOrderAndAvailableChapters() {
        input.resumeFromHistory(manga, -1L) shouldBe volumes.first()
        emptyList<Chapter>().resumeFromHistory(manga, null) shouldBe null
        val partial = volumes.last().copy(lastPageRead = 9)
        listOf(volumes.first(), partial).resumeFromHistory(manga, null) shouldBe partial
    }

    @Test
    fun komgaNeighborsFollowPersistedOrder() {
        val ordered = input.sortedWith(getChapterReadingOrder(manga))
        ordered.map { it.name } shouldBe listOf("013-024", "025-036", "037-048")
        ordered.getOrNull(-1) shouldBe null
        ordered.getOrNull(3) shouldBe null
    }

    @Test
    fun detailSortDirectionDoesNotReverseReading() {
        val reversed = manga.copy(chapterFlags = Manga.CHAPTER_SORT_ASC)
        input.sortedWith(getChapterSort(reversed)) shouldBe volumes.reversed()
        input.sortedWith(getChapterReadingOrder(reversed)) shouldBe volumes
    }

    @Test
    fun filteredGapsAndEqualChapterNumbersKeepSourceOrder() {
        val subset = input.filterNot { it.sourceOrder == 1L }.map { it.copy(chapterNumber = 1.0) }
        subset.sortedWith(getChapterReadingOrder(manga)).map { it.sourceOrder } shouldBe listOf(0L, 2L)
    }

    @Test
    fun explicitNumberSortStillUsesChapterNumbers() {
        val numbered = manga.copy(chapterFlags = Manga.CHAPTER_SORTING_NUMBER)
        input.sortedWith(getChapterReadingOrder(numbered)) shouldBe volumes.reversed()
    }

    @Test
    fun otherSourcesRetainNewestFirstConvention() {
        val other = manga.copy(url = "/manga/123")
        input.sortedWith(getChapterReadingOrder(other)) shouldBe volumes.reversed()
    }
}
