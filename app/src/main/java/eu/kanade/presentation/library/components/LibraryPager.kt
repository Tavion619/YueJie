package eu.kanade.presentation.library.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import eu.kanade.core.preference.PreferenceMutableState
import eu.kanade.tachiyomi.ui.library.LibraryItem
import kotlinx.coroutines.flow.collectLatest
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.util.plus

@Composable
fun LibraryPager(
    state: PagerState,
    mediaKey: String,
    returnToTop: kotlinx.coroutines.flow.Flow<Unit>,
    contentPadding: PaddingValues,
    hasActiveFilters: Boolean,
    selection: Set<Long>,
    searchQuery: String?,
    onGlobalSearchClicked: () -> Unit,
    getCategoryForPage: (Int) -> Category,
    getDisplayMode: (Int) -> PreferenceMutableState<LibraryDisplayMode>,
    getColumnsForOrientation: (Boolean) -> PreferenceMutableState<Int>,
    getItemsForCategory: (Category) -> List<LibraryItem>,
    onClickManga: (Category, LibraryManga) -> Unit,
    onLongClickManga: (Category, LibraryManga) -> Unit,
    onClickContinueReading: ((LibraryManga) -> Unit)?,
) {
    HorizontalPager(
        modifier = Modifier.fillMaxSize(),
        state = state,
        verticalAlignment = Alignment.Top,
    ) { page ->
        if (page !in ((state.currentPage - 1)..(state.currentPage + 1))) {
            // To make sure only one offscreen page is being composed
            return@HorizontalPager
        }
        val category = getCategoryForPage(page)
        val items = getItemsForCategory(category)

        if (items.isEmpty()) {
            LibraryPagerEmptyScreen(
                searchQuery = searchQuery,
                hasActiveFilters = hasActiveFilters,
                contentPadding = contentPadding,
                onGlobalSearchClicked = onGlobalSearchClicked,
            )
            return@HorizontalPager
        }

        val displayMode by getDisplayMode(page)
        val configuration = LocalConfiguration.current
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val configuredColumns by if (displayMode != LibraryDisplayMode.List) {
            remember(isLandscape) { getColumnsForOrientation(isLandscape) }
        } else {
            remember { mutableIntStateOf(0) }
        }
        // Auto columns follow the design: 3 compact columns on phones in portrait.
        val autoLandscapeColumns = (configuration.screenWidthDp / 120).coerceIn(4, 8)
        val columns = if (configuredColumns == 0) {
            when {
                configuration.smallestScreenWidthDp >= 600 -> if (isLandscape) {
                    autoLandscapeColumns.coerceAtLeast(
                        5,
                    )
                } else {
                    5
                }
                isLandscape -> autoLandscapeColumns
                else -> 3
            }
        } else {
            configuredColumns
        }

        val onClickManga: (LibraryManga) -> Unit = { onClickManga(category, it) }
        val onLongClickManga: (LibraryManga) -> Unit = { onLongClickManga(category, it) }

        val modeKey = when (displayMode) {
            LibraryDisplayMode.List -> "List"
            LibraryDisplayMode.CompactGrid -> "CompactGrid"
            LibraryDisplayMode.ComfortableGrid -> "ComfortableGrid"
            LibraryDisplayMode.CoverOnlyGrid -> "CoverOnlyGrid"
        }
        val slot = "$mediaKey:${category.id}:$modeKey:$columns"
        val storage = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("shelf-position", 0)
        val persist = searchQuery.isNullOrBlank() && mediaKey.substringBefore(':').isNotEmpty()
        val key = "$slot:$persist"
        val index = remember(key) { if (persist) storage.getInt(slot, 0).coerceIn(0, items.size) else 0 }
        val offset = remember(key) { if (persist) storage.getInt("$slot.y", 0).coerceAtLeast(0) else 0 }
        val isList = displayMode == LibraryDisplayMode.List
        val grid =
            remember(key) { if (isList) null else androidx.compose.foundation.lazy.grid.LazyGridState(index, offset) }
        val list = remember(key) { if (isList) androidx.compose.foundation.lazy.LazyListState(index, offset) else null }
        androidx.compose.runtime.LaunchedEffect(key, returnToTop, page) {
            returnToTop.collectLatest {
                if (state.currentPage == page) {
                    grid?.animateScrollToItem(0)
                    list?.animateScrollToItem(0)
                }
            }
        }
        eu.kanade.tachiyomi.ui.base.activity.MotionHint(
            state.isScrollInProgress || grid?.isScrollInProgress == true || list?.isScrollInProgress == true,
        )
        if (persist) {
            fun save() {
                val row = list?.firstVisibleItemIndex ?: requireNotNull(grid).firstVisibleItemIndex
                val y = list?.firstVisibleItemScrollOffset ?: requireNotNull(grid).firstVisibleItemScrollOffset
                if (storage.getInt(slot, 0) == row && storage.getInt("$slot.y", 0) == y) return
                storage.edit().putInt(slot, row).putInt("$slot.y", y).apply()
            }
            androidx.lifecycle.compose.LifecycleResumeEffect(key) { onPauseOrDispose { save() } }
            androidx.compose.runtime.LaunchedEffect(key) {
                androidx.compose.runtime.snapshotFlow {
                    grid?.isScrollInProgress == true ||
                        list?.isScrollInProgress == true
                }
                    .collect { if (!it) save() }
            }
        }
        when (displayMode) {
            LibraryDisplayMode.List -> {
                LibraryList(
                    listState = requireNotNull(list),
                    items = items,
                    contentPadding = contentPadding,
                    selection = selection,
                    onClick = onClickManga,
                    onLongClick = onLongClickManga,
                    onClickContinueReading = onClickContinueReading,
                    searchQuery = searchQuery,
                    onGlobalSearchClicked = onGlobalSearchClicked,
                )
            }
            LibraryDisplayMode.CompactGrid, LibraryDisplayMode.CoverOnlyGrid -> {
                LibraryCompactGrid(
                    gridState = requireNotNull(grid),
                    items = items,
                    showTitle = displayMode is LibraryDisplayMode.CompactGrid,
                    columns = columns,
                    contentPadding = contentPadding,
                    selection = selection,
                    onClick = onClickManga,
                    onLongClick = onLongClickManga,
                    onClickContinueReading = onClickContinueReading,
                    searchQuery = searchQuery,
                    onGlobalSearchClicked = onGlobalSearchClicked,
                )
            }
            LibraryDisplayMode.ComfortableGrid -> {
                LibraryComfortableGrid(
                    gridState = requireNotNull(grid),
                    items = items,
                    columns = columns,
                    contentPadding = contentPadding,
                    selection = selection,
                    onClick = onClickManga,
                    onLongClick = onLongClickManga,
                    onClickContinueReading = onClickContinueReading,
                    searchQuery = searchQuery,
                    onGlobalSearchClicked = onGlobalSearchClicked,
                )
            }
        }
    }
}

@Composable
private fun LibraryPagerEmptyScreen(
    searchQuery: String?,
    hasActiveFilters: Boolean,
    contentPadding: PaddingValues,
    onGlobalSearchClicked: () -> Unit,
) {
    val msg = when {
        !searchQuery.isNullOrEmpty() -> MR.strings.no_results_found
        hasActiveFilters -> MR.strings.error_no_match
        else -> MR.strings.information_no_manga_category
    }

    Column(
        modifier = Modifier
            .padding(contentPadding + PaddingValues(8.dp))
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        if (!searchQuery.isNullOrEmpty()) {
            GlobalSearchItem(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
                searchQuery = searchQuery,
                onClick = onGlobalSearchClicked,
            )
        }

        EmptyScreen(
            stringRes = msg,
            modifier = Modifier.weight(1f),
        )
    }
}
