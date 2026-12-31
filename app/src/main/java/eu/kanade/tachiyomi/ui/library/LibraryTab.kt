package eu.kanade.tachiyomi.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.category.components.ChangeCategoryDialog
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.presentation.glass.GlassChip
import eu.kanade.presentation.library.DeleteLibraryMangaDialog
import eu.kanade.presentation.library.LibrarySettingsDialog
import eu.kanade.presentation.library.components.LibraryContent
import eu.kanade.presentation.library.components.LibraryToolbar
import eu.kanade.presentation.manga.components.LibraryBottomActionMenu
import eu.kanade.presentation.more.onboarding.GETTING_STARTED_URL
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.category.CategoryScreen
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import mihon.feature.migration.config.MigrationConfigScreen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Help
import mihon.icons.materialsymbols.rounded.KeyboardArrowRight
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.glass.glassSkin
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.source.local.isLocal
import androidx.compose.ui.res.stringResource as controlText
import eu.kanade.tachiyomi.R as AppR

data object LibraryTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.animated_library)
            return TabOptions(
                index = 0u,
                title = stringResource(MR.strings.label_library),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        requestOpenSettingsSheet()
    }

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()

        val launchGate = eu.kanade.tachiyomi.ui.reader.rememberReaderLaunchGate()
        val viewModel = metroViewModel<LibraryViewModel>()
        val settingsViewModel = metroViewModel<LibrarySettingsViewModel>()
        val state by viewModel.state.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }

        val onClickRefresh: suspend (Category?) -> Boolean = { category ->
            val started = LibraryUpdateWorker.startNow(context.workManager, category)
            if (started) viewModel.refreshMedia()
            scope.launch {
                val msgRes = when {
                    !started -> MR.strings.update_already_running
                    category != null -> MR.strings.updating_category
                    else -> MR.strings.updating_library
                }
                snackbarHostState.showSnackbar(context.stringResource(msgRes))
            }
            started
        }

        Scaffold(
            topBar = { scrollBehavior ->
                val title = state.getToolbarTitle(
                    defaultTitle = stringResource(MR.strings.label_library),
                    defaultCategoryTitle = stringResource(MR.strings.label_default),
                    page = state.coercedActiveCategoryIndex,
                )
                LibraryToolbar(
                    hasActiveFilters = state.hasActiveFilters,
                    selectedCount = state.selection.size,
                    title = title,
                    onClickUnselectAll = viewModel::clearSelection,
                    onClickSelectAll = viewModel::selectAll,
                    onClickInvertSelection = viewModel::invertSelection,
                    onClickFilter = viewModel::showSettingsDialog,
                    onClickRefresh = { scope.launch { onClickRefresh(state.activeCategory) } },
                    onClickGlobalUpdate = { scope.launch { onClickRefresh(null) } },
                    onClickOpenRandomManga = {
                        scope.launch {
                            val randomItem = viewModel.getRandomLibraryItemForCurrentCategory()
                            if (randomItem != null) {
                                navigator.push(MangaScreen(randomItem.libraryManga.manga.id))
                            } else {
                                snackbarHostState.showSnackbar(
                                    context.stringResource(MR.strings.information_no_entries_found),
                                )
                            }
                        }
                    },
                    searchQuery = state.searchQuery,
                    onSearchQueryChange = viewModel::search,
                    // For scroll overlay when no tab
                    scrollBehavior = scrollBehavior.takeIf { !state.showCategoryTabs },
                )
            },
            bottomBar = {
                LibraryBottomActionMenu(
                    visible = state.selectionMode,
                    onChangeCategoryClicked = viewModel::openChangeCategoryDialog,
                    onMarkAsReadClicked = { viewModel.markReadSelection(true) },
                    onMarkAsUnreadClicked = { viewModel.markReadSelection(false) },
                    onDownloadClicked = viewModel::performDownloadAction
                        .takeIf { state.selectedManga.fastAll { !it.isLocal() } },
                    onDeleteClicked = viewModel::openDeleteMangaDialog,
                    onMigrateClicked = {
                        val selection = state.selection
                        viewModel.clearSelection()
                        navigator.push(MigrationConfigScreen(selection))
                    },
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        ) { contentPadding ->
            when {
                state.isLoading -> {
                    LoadingScreen(Modifier.padding(contentPadding))
                }
                state.searchQuery.isNullOrEmpty() && !state.hasActiveFilters && state.isLibraryEmpty &&
                    state.libraryData.mediaTabs.isEmpty() -> {
                    val handler = LocalUriHandler.current
                    EmptyScreen(
                        stringRes = MR.strings.information_empty_library,
                        modifier = Modifier.padding(contentPadding),
                        actions = listOf(
                            EmptyScreenAction(
                                stringRes = MR.strings.getting_started_guide,
                                icon = MaterialSymbols.AutoMirroredRounded.Help,
                                onClick = { handler.openUri(GETTING_STARTED_URL) },
                            ),
                        ),
                    )
                }
                else -> {
                    LibraryContent(
                        isRefreshing = viewModel.refreshing.collectAsStateWithLifecycle().value,
                        returnToTop = viewModel.returnToTop,
                        mediaKey = state.libraryData.selectedMedia.orEmpty() + ":" + state.libraryData.shelfMode,
                        showBars = state.libraryData.showBars,
                        categories = state.displayedCategories,
                        mediaBar = {
                            val data = state.libraryData
                            if (data.mediaTabs.isNotEmpty() && !state.selectionMode) {
                                MediaBar(data, viewModel)
                            }
                        },
                        searchQuery = state.searchQuery,
                        selection = state.selection,
                        contentPadding = contentPadding,
                        currentPage = state.coercedActiveCategoryIndex,
                        hasActiveFilters = state.hasActiveFilters,
                        showPageTabs = state.showCategoryTabs || !state.searchQuery.isNullOrEmpty(),
                        onChangeCurrentPage = viewModel::updateActiveCategoryIndex,
                        onClickManga = { if (navigator.lastItem !is MangaScreen) navigator.push(MangaScreen(it)) },
                        onContinueReadingClicked = { it: LibraryManga ->
                            scope.launch {
                                val ticket = launchGate.begin() ?: return@launch
                                var started = false
                                try {
                                    val chapter = viewModel.getNextUnreadChapter(it.manga)
                                    if (!launchGate.owns(ticket) || navigator.lastItem is MangaScreen) return@launch
                                    if (chapter == null) {
                                        val message = context.stringResource(MR.strings.no_next_chapter)
                                        snackbarHostState.showSnackbar(message)
                                    } else {
                                        context.startActivity(
                                            ReaderActivity.newIntent(context, chapter.mangaId, chapter.id),
                                        )
                                        started = true
                                    }
                                } finally {
                                    if (!started) launchGate.cancel(ticket)
                                }
                            }
                            Unit
                        }.takeIf { state.showMangaContinueButton },
                        onToggleSelection = viewModel::toggleSelection,
                        onToggleRangeSelection = viewModel::toggleRangeSelection,
                        onRefresh = { onClickRefresh(state.activeCategory) },
                        onGlobalSearchClicked = {
                            navigator.push(GlobalSearchScreen(viewModel.state.value.searchQuery ?: ""))
                        },
                        getItemCountForCategory = { state.getItemCountForCategory(it) },
                        getDisplayMode = { viewModel.getDisplayMode() },
                        getColumnsForOrientation = { viewModel.getColumnsForOrientation(it) },
                        getItemsForCategory = { state.getItemsForCategory(it) },
                    )
                }
            }
        }

        val onDismissRequest = viewModel::closeDialog
        when (val dialog = state.dialog) {
            is LibraryViewModel.Dialog.SettingsSheet -> run {
                LibrarySettingsDialog(
                    onDismissRequest = onDismissRequest,
                    viewModel = settingsViewModel,
                    category = state.activeCategory,
                )
            }
            is LibraryViewModel.Dialog.ChangeCategory -> {
                ChangeCategoryDialog(
                    initialSelection = dialog.initialSelection,
                    onDismissRequest = onDismissRequest,
                    onEditCategories = {
                        viewModel.clearSelection()
                        navigator.push(CategoryScreen())
                    },
                    onConfirm = { include, exclude ->
                        viewModel.clearSelection()
                        viewModel.setMangaCategories(dialog.manga, include, exclude)
                    },
                )
            }
            is LibraryViewModel.Dialog.DeleteManga -> {
                DeleteLibraryMangaDialog(
                    containsLocalManga = dialog.manga.any(Manga::isLocal),
                    onDismissRequest = onDismissRequest,
                    onConfirm = { deleteManga, deleteChapter ->
                        viewModel.removeMangas(dialog.manga, deleteManga, deleteChapter)
                        viewModel.clearSelection()
                    },
                )
            }
            null -> {}
        }

        // The tab pages stay composed while another tab is selected (pager-style slide), so only
        // intercept back presses while the Library tab is actually the current one.
        val isCurrentTab =
            LocalTabNavigator.current.current == this && navigator.lastItem == HomeScreen
        BackHandler(enabled = isCurrentTab && (state.selectionMode || state.searchQuery != null)) {
            when {
                state.selectionMode -> viewModel.clearSelection()
                state.searchQuery != null -> viewModel.search(null)
            }
        }

        LaunchedEffect(state.selectionMode, state.dialog) {
            HomeScreen.showBottomNav(!state.selectionMode)
        }

        LaunchedEffect(state.isLoading) {
            if (!state.isLoading) {
                (context as? MainActivity)?.ready = true
            }
        }
        // Lets startup be measured up to the library, not just its loading screen
        ReportDrawnWhen { !state.isLoading }

        LaunchedEffect(Unit) {
            launch { queryEvent.receiveAsFlow().collect(viewModel::search) }
            launch { requestSettingsSheetEvent.receiveAsFlow().collectLatest { viewModel.showSettingsDialog() } }
        }
    }

    // For invoking search from other screen
    private val queryEvent = Channel<String>()
    suspend fun search(query: String) = queryEvent.send(query)

    // For opening settings sheet in LibraryController
    private val requestSettingsSheetEvent = Channel<Unit>()
    private suspend fun requestOpenSettingsSheet() = requestSettingsSheetEvent.send(Unit)
}

@androidx.compose.runtime.Composable
private fun MediaBar(data: LibraryViewModel.LibraryData, viewModel: LibraryViewModel) {
    val feedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val mode = remember { androidx.compose.runtime.mutableStateOf(false) }
    val manualMessage by viewModel.syncMessage.collectAsStateWithLifecycle()
    val startupWarning by viewModel.startupWarning.collectAsStateWithLifecycle()
    val message = manualMessage.ifBlank { startupWarning }
    val tabs = data.mediaTabs
    val choice = ShelfChoice.from(data.shelfMode)
    val labels = listOf(
        controlText(AppR.string.yj_default),
        controlText(AppR.string.yj_recent),
        controlText(AppR.string.yj_updated),
        controlText(AppR.string.yj_unread),
        controlText(AppR.string.yj_finished),
    )
    val selected = tabs.indexOfFirst { it.id == data.selectedMedia }.coerceAtLeast(0)
    val offset = rememberScrollState()
    val libraries = remember { androidx.compose.runtime.mutableStateOf(false) }
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val preferred = remember(tabs, measure, density) {
        val title = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        val badge = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        val width = tabs.maxOf {
            measure.measure(it.name, title, maxLines = 1).size.width +
                measure.measure(it.count.toString(), badge, maxLines = 1).size.width
        }
        with(density) { (width.toDp() + 40.dp).coerceIn(100.dp, 260.dp) }
    }
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
            val overflow = tabs.size > 1 && preferred * tabs.size > maxWidth
            val available = (maxWidth - if (overflow) 48.dp else 0.dp).coerceAtLeast(1.dp)
            val cell = minOf(preferred, available)
            val px = with(androidx.compose.ui.platform.LocalDensity.current) { cell.roundToPx() }
            androidx.compose.runtime.LaunchedEffect(selected, px, offset.viewportSize) {
                val inset = (offset.viewportSize - px).coerceAtLeast(0) / 2
                if (offset.viewportSize > 0) offset.scrollTo((px * selected - inset).coerceAtLeast(0))
            }
            androidx.compose.foundation.layout.Box(
                Modifier.width(available).horizontalScroll(offset, enabled = overflow),
            ) {
                eu.kanade.presentation.glass.GlassSegmented(
                    items = tabs.map { it.name },
                    selectedIndex = selected,
                    modifier = Modifier.width(cell * tabs.size),
                    onSelected = { index ->
                        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (index == selected) {
                            viewModel.returnToTop.tryEmit(Unit)
                        } else {
                            viewModel.selectMedia(tabs[index].id)
                        }
                    },
                    dragEnabled = !overflow,
                    counts = tabs.map { it.count.toString() },
                )
            }
            if (overflow) {
                androidx.compose.foundation.layout.Box(Modifier.align(androidx.compose.ui.Alignment.CenterEnd)) {
                    val description = controlText(AppR.string.yj_media_picker, selected + 1, tabs.size)
                    eu.kanade.presentation.glass.GlassIconButton(
                        icon = MaterialSymbols.Rounded.KeyboardArrowRight,
                        contentDescription = description,
                        modifier = Modifier.rotate(90f),
                        active = libraries.value,
                        onClick = { libraries.value = true },
                    )
                    DropdownMenu(
                        offset = androidx.compose.ui.unit.DpOffset.Zero,

                        expanded = libraries.value,
                        onDismissRequest = { libraries.value = false },
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            androidx.compose.material3.DropdownMenuItem(
                                modifier = Modifier.semantics { this.selected = index == selected }.then(
                                    if (index == selected) Modifier.glassSkin(selected = true) else Modifier,
                                ),
                                text = { androidx.compose.material3.Text("${tab.name}  ${tab.count}") },

                                onClick = {
                                    libraries.value = false
                                    if (index ==
                                        selected
                                    ) {
                                        viewModel.returnToTop.tryEmit(Unit)
                                    } else {
                                        viewModel.selectMedia(tab.id)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        androidx.compose.foundation.layout.Box {
            val count = choice.activeCount
            val suffix = if (count == 0) "" else " · $count"
            GlassChip(controlText(AppR.string.yj_sort) + suffix, selected = mode.value || count > 0) {
                mode.value = true
            }
            DropdownMenu(
                offset = androidx.compose.ui.unit.DpOffset.Zero,
                expanded = mode.value,
                onDismissRequest = { mode.value = false },
            ) {
                labels.forEachIndexed { index, label ->
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = Modifier.semantics { this.selected = choice.selected(index) }.then(
                            if (choice.selected(index)) Modifier.glassSkin(selected = true) else Modifier,
                        ),
                        text = {
                            androidx.compose.material3.Text(
                                if (index == 0 && count > 0) controlText(AppR.string.yj_reset_filters) else label,
                            )
                        },

                        onClick = {
                            data.selectedMedia?.let { viewModel.shelfMode(it, index) }
                        },
                    )
                }
                androidx.compose.material3.DropdownMenuItem(
                    modifier = Modifier.semantics { this.selected = data.showBars }.then(
                        if (data.showBars) Modifier.glassSkin(selected = true) else Modifier,
                    ),
                    text = {
                        androidx.compose.material3.Text(controlText(AppR.string.yj_bars))
                    },

                    onClick = { viewModel.toggleBars() },
                )
            }
        }
    }
    val retry by viewModel.syncFailed.collectAsStateWithLifecycle()
    if (retry || startupWarning.isNotBlank()) {
        GlassChip(controlText(AppR.string.yj_retry)) {
            viewModel.refreshMedia(retry = true)
        }
    }
    if (message.isNotBlank()) {
        androidx.compose.material3.Text(
            message,
            Modifier.padding(horizontal = 16.dp),
        )
    }
}
