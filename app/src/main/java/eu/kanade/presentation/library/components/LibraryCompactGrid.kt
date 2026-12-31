package eu.kanade.presentation.library.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import eu.kanade.tachiyomi.ui.library.LibraryItem
import mihon.app.di.appGraph
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun LibraryCompactGrid(
    items: List<LibraryItem>,
    showTitle: Boolean,
    columns: Int,
    contentPadding: PaddingValues,
    selection: Set<Long>,
    onClick: (LibraryManga) -> Unit,
    onLongClick: (LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
) {
    LazyLibraryGrid(
        gridState = gridState,
        modifier = Modifier.fillMaxSize(),
        columns = columns,
        contentPadding = contentPadding,
    ) {
        globalSearchItem(searchQuery, onGlobalSearchClicked)

        items(
            items = items,
            key = { it.libraryManga.manga.id },
            contentType = { "library_compact_grid_item" },
        ) { libraryItem ->
            val manga = libraryItem.libraryManga.manga
            val library = LocalContext.current.appGraph.epubLibrary
            val ebook = androidx.compose.ui.res.stringResource(eu.kanade.tachiyomi.R.string.yj_book)
            val owner = LocalLifecycleOwner.current
            val progress = androidx.compose.runtime.remember(manga.id, manga.source) {
                androidx.compose.runtime.mutableStateOf<Float?>(null)
            }
            val label = key(manga.id, manga.source) {
                produceState<String?>(null, owner, manga.lastUpdate, libraryItem.libraryManga.totalChapters) {
                    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        progress.value = null
                        kotlinx.coroutines.delay(220L)
                        value = library.shelfLabel(manga.id, manga.source, { progress.value = it }) { value = ebook }
                    }
                }.value
            }
            MangaCompactGridItem(
                readingProgress = if (!LocalShelfBars.current) {
                    null
                } else if (label != null || progress.value != null) {
                    progress.value
                } else {
                    val book = libraryItem.libraryManga
                    if (book.totalChapters > 0) 1f - book.unreadCount.toFloat() / book.totalChapters else null
                },
                isSelected = manga.id in selection,
                title = manga.title.takeIf { showTitle },
                author = manga.author?.trim().orEmpty(),
                subtitle =
                label ?: stringResource(MR.strings.library_chapter_count, libraryItem.libraryManga.totalChapters),
                coverData = MangaCover(
                    mangaId = manga.id,
                    sourceId = manga.source,
                    isMangaFavorite = manga.favorite,
                    url = manga.thumbnailUrl,
                    lastModified = manga.coverLastModified,
                ),
                coverBadgeStart = null,
                coverBadgeEnd = {
                    DownloadsBadge(count = libraryItem.badges.downloadCount)
                    if (label == null) UnreadBadge(count = libraryItem.badges.unreadCount)
                },
                onLongClick = { onLongClick(libraryItem.libraryManga) },
                onClick = { onClick(libraryItem.libraryManga) },
                onClickContinueReading = if (onClickContinueReading != null &&
                    libraryItem.libraryManga.totalChapters > 0
                ) {
                    { onClickContinueReading(libraryItem.libraryManga) }
                } else {
                    null
                },
            )
        }
    }
}
