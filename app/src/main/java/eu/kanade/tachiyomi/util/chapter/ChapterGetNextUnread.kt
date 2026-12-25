package eu.kanade.tachiyomi.util.chapter

import eu.kanade.domain.chapter.model.applyFilters
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

/**
 * Whether the visually displayed chapter list runs from earlier chapters to later chapters.
 *
 * Note that [Manga.sortDescending] is not sufficient on its own: with source-order sorting,
 * descending means ascending [Chapter.sourceOrder] (earliest chapter first), while with
 * number/date/alphabet sorting, descending means latest chapter first.
 */
private fun Manga.displaysAscending(): Boolean =
    (sorting == Manga.CHAPTER_SORTING_SOURCE) == sortDescending()

/**
 * Gets next unread chapter with filters and sorting applied.
 *
 * Prefers a partially read chapter (resume point), then falls back to the first unread chapter
 * in reading order so the result matches the chapter list shown on the detail screen.
 */
fun List<Chapter>.getNextUnread(manga: Manga, downloadManager: DownloadManager): Chapter? {
    val chapters = applyFilters(manga, downloadManager)
    return chapters.firstOrNull { !it.read && it.lastPageRead > 0L }
        ?: if (manga.displaysAscending()) {
            chapters.firstOrNull { !it.read }
        } else {
            chapters.lastOrNull { !it.read }
        }
}

/**
 * Gets next unread chapter with filters and sorting applied.
 */
fun List<ChapterList.Item>.getNextUnread(manga: Manga): Chapter? {
    val chapters = applyFilters(manga).toList()
    return chapters.firstOrNull { !it.chapter.read && it.chapter.lastPageRead > 0L }?.chapter
        ?: if (manga.displaysAscending()) {
            chapters.firstOrNull { !it.chapter.read }?.chapter
        } else {
            chapters.lastOrNull { !it.chapter.read }?.chapter
        }
}
