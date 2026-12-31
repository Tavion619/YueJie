package eu.kanade.presentation.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.relativeDateText
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.GlassGroupCard
import eu.kanade.presentation.glass.GlassIconButton
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.glass.topHeaderScrim
import eu.kanade.presentation.history.components.HistoryItem
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import eu.kanade.presentation.util.rememberIs24HourSystem
import eu.kanade.tachiyomi.ui.history.HistoryViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.datetime.LocalDate
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.DeleteSweep
import mihon.icons.materialsymbols.rounded.Search
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.clearFocusOnSoftKeyboardHide
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.presentation.core.util.plus
import tachiyomi.presentation.core.util.runOnEnterKeyPressed

@Composable
fun HistoryScreen(
    state: HistoryViewModel.State,
    snackbarHostState: SnackbarHostState,
    onSearchQueryChange: (String?) -> Unit,
    onClickCover: (mangaId: Long) -> Unit,
    onClickResume: (mangaId: Long, chapterId: Long) -> Unit,
    onClickFavorite: (mangaId: Long) -> Unit,
    onDialogChange: (HistoryViewModel.Dialog?) -> Unit,
) {
    val totalCount = remember(state.list) {
        state.list?.count { it is HistoryUiModel.Item }
    }
    Scaffold(
        topBar = {
            HistoryToolbar(
                count = totalCount,
                searchQuery = state.searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onClearAll = {
                    onDialogChange(HistoryViewModel.Dialog.DeleteAll)
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        state.list.let {
            if (it == null) {
                LoadingScreen(Modifier.padding(contentPadding))
            } else if (it.isEmpty()) {
                val msg = if (!state.searchQuery.isNullOrEmpty()) {
                    MR.strings.no_results_found
                } else {
                    MR.strings.information_no_recent_manga
                }
                EmptyScreen(
                    stringRes = msg,
                    modifier = Modifier.padding(contentPadding),
                )
            } else {
                HistoryScreenContent(
                    history = it,
                    contentPadding = contentPadding,
                    onClickCover = { history -> onClickCover(history.mangaId) },
                    onClickResume = { history -> onClickResume(history.mangaId, history.chapterId) },
                    onClickDelete = { item -> onDialogChange(HistoryViewModel.Dialog.Delete(item)) },
                    onClickFavorite = { history -> onClickFavorite(history.mangaId) },
                )
            }
        }
    }
}

@Composable
private fun HistoryToolbar(
    count: Int?,
    searchQuery: String?,
    onSearchQueryChange: (String?) -> Unit,
    onClearAll: () -> Unit,
) {
    AnimatedContent(
        targetState = searchQuery != null,
        transitionSpec = {
            // Sequential: old toolbar fades out first, new one fades in afterwards.
            // Overlapping the two toolbars leaves the header text ghosting under the search bar.
            fadeIn(tween(durationMillis = 150, delayMillis = 90)) togetherWith
                fadeOut(tween(durationMillis = 90))
        },
        label = "historyToolbarMode",
    ) { searching ->
        if (searching) {
            HistorySearchBar(
                searchQuery = searchQuery.orEmpty(),
                onSearchQueryChange = onSearchQueryChange,
            )
        } else {
            HistoryHeader(
                count = count,
                onSearch = { onSearchQueryChange("") },
                onClearAll = onClearAll,
            )
        }
    }
}

@Composable
private fun HistoryHeader(
    count: Int?,
    onSearch: () -> Unit,
    onClearAll: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .topHeaderScrim()
            .statusBarsPadding()
            .height(84.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 18.dp, end = 14.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(MR.strings.history),
                    maxLines = 1,
                    color = tokens.ink,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.9).sp,
                    overflow = TextOverflow.Ellipsis,
                )
                if (count != null) {
                    Text(
                        text = stringResource(MR.strings.history_recent_summary, count),
                        color = tokens.ink3,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = MaterialSymbols.Rounded.Search,
                    contentDescription = stringResource(MR.strings.action_search),
                    size = 42.dp,
                    onClick = onSearch,
                )
                GlassIconButton(
                    icon = MaterialSymbols.Rounded.DeleteSweep,
                    contentDescription = stringResource(MR.strings.pref_clear_history),
                    size = 42.dp,
                    onClick = onClearAll,
                )
            }
        }
    }
}

@Composable
private fun HistorySearchBar(
    searchQuery: String,
    onSearchQueryChange: (String?) -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val focusRequester = remember { FocusRequester() }
    val searchFieldState = rememberTextFieldState(searchQuery)
    val currentOnChangeSearchQuery by rememberUpdatedState(onSearchQueryChange)
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }
            .drop(1)
            .collect { currentOnChangeSearchQuery(it) }
    }
    LaunchedEffect(searchQuery) {
        if (searchQuery != searchFieldState.text.toString()) {
            searchFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    val closeSearch: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
        onSearchQueryChange(null)
    }
    val submitSearch: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .topHeaderScrim()
            .statusBarsPadding()
            .height(62.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            icon = MaterialSymbols.AutoMirroredRounded.ArrowBack,
            contentDescription = stringResource(MR.strings.action_bar_up_description),
            size = 42.dp,
            onClick = closeSearch,
        )
        Spacer(Modifier.width(8.dp))
        GlassSurface(
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
            depth = GlassDepth.COMPACT,
            shape = remember { ContinuousRoundedCornerShape(23.dp) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Search,
                    contentDescription = null,
                    tint = tokens.ink3,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchFieldState.text.isEmpty()) {
                        Text(
                            text = stringResource(MR.strings.history_search_hint),
                            color = tokens.ink3,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        state = searchFieldState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .runOnEnterKeyPressed(action = submitSearch)
                            .clearFocusOnSoftKeyboardHide(),
                        textStyle = TextStyle(color = tokens.ink, fontSize = 14.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { submitSearch() },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        cursorBrush = SolidColor(tokens.accent),
                    )
                }
                if (searchFieldState.text.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable {
                                searchFieldState.clearText()
                                currentOnChangeSearchQuery("")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Close,
                            contentDescription = stringResource(MR.strings.action_reset),
                            tint = tokens.ink3,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(MR.strings.action_cancel),
            color = tokens.accent,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(ContinuousRoundedCornerShape(12.dp))
                .clickable(onClick = closeSearch)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun HistoryScreenContent(
    history: List<HistoryUiModel>,
    contentPadding: PaddingValues,
    onClickCover: (HistoryWithRelations) -> Unit,
    onClickResume: (HistoryWithRelations) -> Unit,
    onClickDelete: (HistoryWithRelations) -> Unit,
    onClickFavorite: (HistoryWithRelations) -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val locale = LocalLocale.current
    val is24HourSystem = rememberIs24HourSystem()
    val timeFormat by remember { context.appGraph.uiPreferences.timeFormat }.collectAsState()
    val timeFormatter = remember(timeFormat, locale, is24HourSystem) {
        UiPreferences.timeFormat(timeFormat, locale.platformLocale, is24HourSystem)
    }

    val sections = remember(history) {
        val result = mutableListOf<Pair<LocalDate?, List<HistoryWithRelations>>>()
        var currentDate: LocalDate? = null
        var currentItems = mutableListOf<HistoryWithRelations>()
        fun flush() {
            if (currentItems.isNotEmpty() || currentDate != null) {
                result += currentDate to currentItems
                currentItems = mutableListOf()
            }
        }
        history.forEach { model ->
            when (model) {
                is HistoryUiModel.Header -> {
                    flush()
                    currentDate = model.date
                }
                is HistoryUiModel.Item -> currentItems += model.item
            }
        }
        flush()
        result
    }

    FastScrollLazyColumn(
        contentPadding = contentPadding + PaddingValues(bottom = eu.kanade.tachiyomi.ui.home.DockClearance),
    ) {
        items(
            items = sections,
            key = { (date, _) -> "history-section-${date ?: "none"}" },
        ) { (date, items) ->
            Column(modifier = Modifier.animateItem()) {
                HistoryGroupHeader(date = date, count = items.size)
                GlassGroupCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    items.forEachIndexed { index, value ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 68.dp, end = 14.dp),
                                color = tokens.divider,
                            )
                        }
                        HistoryItem(
                            history = value,
                            timeFormatter = timeFormatter,
                            onClickCover = { onClickCover(value) },
                            onClickResume = { onClickResume(value) },
                            onClickDelete = { onClickDelete(value) },
                            onClickFavorite = { onClickFavorite(value) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun HistoryGroupHeader(
    date: LocalDate?,
    count: Int,
) {
    val tokens = LocalGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = relativeDateText(date),
            color = tokens.ink2,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(MR.strings.history_group_count, count),
            color = tokens.ink3,
            fontSize = 11.sp,
        )
    }
}

sealed interface HistoryUiModel {
    data class Header(val date: LocalDate) : HistoryUiModel
    data class Item(val item: HistoryWithRelations) : HistoryUiModel
}

@PreviewLightDark
@Composable
internal fun HistoryScreenPreviews(
    @PreviewParameter(HistoryviewModelStateProvider::class)
    historyState: HistoryViewModel.State,
) {
    TachiyomiPreviewTheme {
        HistoryScreen(
            state = historyState,
            snackbarHostState = SnackbarHostState(),
            onSearchQueryChange = {},
            onClickCover = {},
            onClickResume = { _, _ -> run {} },
            onDialogChange = {},
            onClickFavorite = {},
        )
    }
}
