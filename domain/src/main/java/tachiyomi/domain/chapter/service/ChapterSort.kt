package tachiyomi.domain.chapter.service

import tachiyomi.core.common.util.lang.compareToWithCollator
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

private val komgaSeries = Regex("/api/v1/series/[A-Za-z0-9_-]+")

/** Reading order is independent of the direction selected for the details screen. */
fun getChapterReadingOrder(manga: Manga): Comparator<Chapter> {
    // KomgaSource stores numberSort ascending, unlike Mihon's newest-first source convention.
    // Use the persisted index, including for downloaded chapters without a live source.
    if (manga.sorting == Manga.CHAPTER_SORTING_SOURCE && komgaSeries.matches(manga.url)) {
        return compareBy { it.sourceOrder }
    }
    return Comparator(getChapterSort(manga, sortDescending = false))
}

/** Use the visit, not the largest page number or the first unfinished chapter in display order. */
fun List<Chapter>.resumeFromHistory(manga: Manga, lastVisited: Long?): Chapter? {
    firstOrNull { it.id == lastVisited }?.let { return it }
    val order = getChapterReadingOrder(manga)
    return filter { !it.read && it.lastPageRead > 0 }.minWithOrNull(order)
        ?: filterNot { it.read }.minWithOrNull(order)
        ?: minWithOrNull(order)
}

fun getChapterSort(
    manga: Manga,
    sortDescending: Boolean = manga.sortDescending(),
): (
    Chapter,
    Chapter,
) -> Int {
    return when (manga.sorting) {
        Manga.CHAPTER_SORTING_SOURCE -> when (sortDescending) {
            true -> { c1, c2 -> c1.sourceOrder.compareTo(c2.sourceOrder) }
            false -> { c1, c2 -> c2.sourceOrder.compareTo(c1.sourceOrder) }
        }
        Manga.CHAPTER_SORTING_NUMBER -> when (sortDescending) {
            true -> { c1, c2 -> c2.chapterNumber.compareTo(c1.chapterNumber) }
            false -> { c1, c2 -> c1.chapterNumber.compareTo(c2.chapterNumber) }
        }
        Manga.CHAPTER_SORTING_UPLOAD_DATE -> when (sortDescending) {
            true -> { c1, c2 -> compareValues(c2.dateUpload, c1.dateUpload) }
            false -> { c1, c2 -> compareValues(c1.dateUpload, c2.dateUpload) }
        }
        Manga.CHAPTER_SORTING_ALPHABET -> when (sortDescending) {
            true -> { c1, c2 -> c2.name.compareToWithCollator(c1.name) }
            false -> { c1, c2 -> c1.name.compareToWithCollator(c2.name) }
        }
        else -> throw NotImplementedError("Invalid chapter sorting method: ${manga.sorting}")
    }
}
