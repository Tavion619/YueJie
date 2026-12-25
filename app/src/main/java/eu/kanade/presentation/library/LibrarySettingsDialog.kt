package eu.kanade.presentation.library

import android.content.res.Configuration
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.glass.GlassButton
import eu.kanade.presentation.glass.GlassSegmented
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.tachiyomi.ui.library.LibrarySettingsViewModel
import eu.kanade.tachiyomi.util.system.isReleaseBuildType
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.TriState
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryDisplayMode
import tachiyomi.domain.library.model.LibrarySort
import tachiyomi.domain.library.model.sort
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Composable
fun LibrarySettingsDialog(
    onDismissRequest: () -> Unit,
    viewModel: LibrarySettingsViewModel,
    category: Category?,
) {
    val tabTitles = listOf(
        stringResource(MR.strings.action_filter),
        stringResource(MR.strings.action_sort),
        stringResource(MR.strings.action_display),
    )
    var selectedTab by remember { mutableIntStateOf(0) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 760.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp, 4.dp)
                        .clip(ContinuousRoundedCornerShape(50))
                        .background(LocalGlassTokens.current.ink3.copy(alpha = 0.45f)),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.library_filter_title),
                    color = LocalGlassTokens.current.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(MR.strings.action_reset),
                    color = LocalGlassTokens.current.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(ContinuousRoundedCornerShape(12.dp))
                        .clickable { viewModel.resetFilters() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            GlassSegmented(
                items = tabTitles,
                selectedIndex = selectedTab,
                onSelected = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(4.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .animateContentSize()
                    .padding(top = 4.dp),
            ) {
                when (selectedTab) {
                    0 -> FilterPage(viewModel = viewModel)
                    1 -> SortPage(category = category, viewModel = viewModel)
                    2 -> DisplayPage(viewModel = viewModel)
                }
            }
            GlassButton(
                text = stringResource(MR.strings.library_filter_apply),
                fillWidth = true,
                onClick = onDismissRequest,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun GlassSectionLabel(text: String) {
    Text(
        text = text,
        color = LocalGlassTokens.current.ink2,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 26.dp, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun GlassRowGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(22.dp) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        tokens.insetStrong.copy(alpha = 0.88f),
                        tokens.inset.copy(alpha = 0.78f),
                    ),
                ),
            )
            .border(1.dp, tokens.insetStroke, shape),
        content = content,
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp),
        color = LocalGlassTokens.current.divider,
    )
}

@Composable
private fun GlassCheckCircle(
    checked: Boolean,
    indeterminate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    when {
        checked -> Box(
            modifier = modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(tokens.primaryFrom, tokens.primaryTo))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
        indeterminate -> Box(
            modifier = modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(tokens.accent.copy(alpha = 0.14f))
                .border(1.5.dp, tokens.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp, 2.dp)
                    .clip(CircleShape)
                    .background(tokens.accent),
            )
        }
        else -> Box(
            modifier = modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (tokens.isDark) 0.08f else 0.72f))
                .border(1.dp, tokens.ink3.copy(alpha = 0.28f), CircleShape),
        )
    }
}

@Composable
private fun GlassOptionRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean = false,
    indeterminate: Boolean = false,
    enabled: Boolean = true,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    val tokens = LocalGlassTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = tokens.ink,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = tokens.ink3,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                color = tokens.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        GlassCheckCircle(checked = checked, indeterminate = indeterminate)
    }
}

@Composable
private fun CheckPreferenceRow(
    label: String,
    preference: Preference<Boolean>,
    subtitle: String? = null,
) {
    val checked by preference.collectAsState()
    GlassOptionRow(
        title = label,
        subtitle = subtitle,
        checked = checked,
        onClick = { preference.set(!checked) },
    )
}

@Composable
private fun ColumnScope.FilterPage(
    viewModel: LibrarySettingsViewModel,
) {
    val filterDownloaded by viewModel.libraryPreferences.filterDownloaded.collectAsState()
    val downloadedOnly by viewModel.preferences.downloadedOnly.collectAsState()
    val autoUpdateMangaRestrictions by viewModel.libraryPreferences.autoUpdateMangaRestrictions.collectAsState()

    GlassSectionLabel(stringResource(MR.strings.library_filter_group_status))
    GlassRowGroup {
        GlassOptionRow(
            title = stringResource(MR.strings.label_downloaded),
            subtitle = stringResource(MR.strings.library_filter_local_chapters),
            checked = if (downloadedOnly) true else filterDownloaded == TriState.ENABLED_IS,
            indeterminate = !downloadedOnly && filterDownloaded == TriState.ENABLED_NOT,
            enabled = !downloadedOnly,
            onClick = { viewModel.toggleFilter(LibraryPreferences::filterDownloaded) },
        )
        RowDivider()
        val filterUnread by viewModel.libraryPreferences.filterUnread.collectAsState()
        GlassOptionRow(
            title = stringResource(MR.strings.action_filter_unread),
            subtitle = stringResource(MR.strings.library_filter_unread_subtitle),
            checked = filterUnread == TriState.ENABLED_IS,
            indeterminate = filterUnread == TriState.ENABLED_NOT,
            onClick = { viewModel.toggleFilter(LibraryPreferences::filterUnread) },
        )
        RowDivider()
        val filterStarted by viewModel.libraryPreferences.filterStarted.collectAsState()
        GlassOptionRow(
            title = stringResource(MR.strings.label_started),
            subtitle = stringResource(MR.strings.library_filter_started_subtitle),
            checked = filterStarted == TriState.ENABLED_IS,
            indeterminate = filterStarted == TriState.ENABLED_NOT,
            onClick = { viewModel.toggleFilter(LibraryPreferences::filterStarted) },
        )
        RowDivider()
        val filterCompleted by viewModel.libraryPreferences.filterCompleted.collectAsState()
        GlassOptionRow(
            title = stringResource(MR.strings.completed),
            subtitle = stringResource(MR.strings.library_filter_completed_subtitle),
            checked = filterCompleted == TriState.ENABLED_IS,
            indeterminate = filterCompleted == TriState.ENABLED_NOT,
            onClick = { viewModel.toggleFilter(LibraryPreferences::filterCompleted) },
        )
        RowDivider()
        val filterBookmarked by viewModel.libraryPreferences.filterBookmarked.collectAsState()
        GlassOptionRow(
            title = stringResource(MR.strings.action_filter_bookmarked),
            subtitle = stringResource(MR.strings.library_filter_bookmarked_subtitle),
            checked = filterBookmarked == TriState.ENABLED_IS,
            indeterminate = filterBookmarked == TriState.ENABLED_NOT,
            onClick = { viewModel.toggleFilter(LibraryPreferences::filterBookmarked) },
        )
        if ((!isReleaseBuildType) && LibraryPreferences.MANGA_OUTSIDE_RELEASE_PERIOD in autoUpdateMangaRestrictions) {
            val filterIntervalCustom by viewModel.libraryPreferences.filterIntervalCustom.collectAsState()
            RowDivider()
            GlassOptionRow(
                title = stringResource(MR.strings.action_filter_interval_custom),
                subtitle = stringResource(MR.strings.library_filter_interval_subtitle),
                checked = filterIntervalCustom == TriState.ENABLED_IS,
                indeterminate = filterIntervalCustom == TriState.ENABLED_NOT,
                onClick = { viewModel.toggleFilter(LibraryPreferences::filterIntervalCustom) },
            )
        }
    }

    val trackers by viewModel.trackersFlow.collectAsState()
    if (trackers.isNotEmpty()) {
        GlassSectionLabel(stringResource(MR.strings.library_filter_group_tracking))
        GlassRowGroup {
            trackers.forEachIndexed { index, service ->
                if (index > 0) RowDivider()
                val filterTracker by viewModel.libraryPreferences
                    .filterTracking(service.id.toInt())
                    .collectAsState()
                GlassOptionRow(
                    title = service.name,
                    checked = filterTracker == TriState.ENABLED_IS,
                    indeterminate = filterTracker == TriState.ENABLED_NOT,
                    onClick = { viewModel.toggleTracker(service.id.toInt()) },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ColumnScope.SortPage(
    category: Category?,
    viewModel: LibrarySettingsViewModel,
) {
    val trackers by viewModel.trackersFlow.collectAsState()
    val sortingMode = category.sort.type
    val sortDescending = !category.sort.isAscending

    val options = remember(trackers.isEmpty()) {
        val trackerMeanPair = if (trackers.isNotEmpty()) {
            MR.strings.action_sort_tracker_score to LibrarySort.Type.TrackerMean
        } else {
            null
        }
        listOfNotNull(
            MR.strings.action_sort_alpha to LibrarySort.Type.Alphabetical,
            MR.strings.action_sort_total to LibrarySort.Type.TotalChapters,
            MR.strings.action_sort_last_read to LibrarySort.Type.LastRead,
            MR.strings.action_sort_last_manga_update to LibrarySort.Type.LastUpdate,
            MR.strings.action_sort_unread_count to LibrarySort.Type.UnreadCount,
            MR.strings.action_sort_latest_chapter to LibrarySort.Type.LatestChapter,
            MR.strings.action_sort_chapter_fetch_date to LibrarySort.Type.ChapterFetchDate,
            MR.strings.action_sort_date_added to LibrarySort.Type.DateAdded,
            trackerMeanPair,
            MR.strings.action_sort_random to LibrarySort.Type.Random,
        ).distinct()
    }

    GlassSectionLabel(stringResource(MR.strings.library_filter_group_sort))
    GlassRowGroup {
        options.forEachIndexed { index, (titleRes, mode) ->
            if (index > 0) RowDivider()
            val selected = sortingMode == mode
            GlassOptionRow(
                title = stringResource(titleRes),
                subtitle = when {
                    !selected -> null
                    mode == LibrarySort.Type.Random -> stringResource(MR.strings.library_sort_random_hint)
                    sortDescending -> stringResource(MR.strings.library_sort_desc_hint)
                    else -> stringResource(MR.strings.library_sort_asc_hint)
                },
                checked = selected,
                onClick = {
                    if (mode == LibrarySort.Type.Random) {
                        viewModel.setSort(category, mode, LibrarySort.Direction.Ascending)
                        return@GlassOptionRow
                    }
                    val isTogglingDirection = sortingMode == mode
                    val direction = when {
                        isTogglingDirection -> if (sortDescending) {
                            LibrarySort.Direction.Ascending
                        } else {
                            LibrarySort.Direction.Descending
                        }
                        else -> if (sortDescending) {
                            LibrarySort.Direction.Descending
                        } else {
                            LibrarySort.Direction.Ascending
                        }
                    }
                    viewModel.setSort(category, mode, direction)
                },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

private val displayModes = listOf(
    MR.strings.action_display_grid to LibraryDisplayMode.CompactGrid,
    MR.strings.action_display_comfortable_grid to LibraryDisplayMode.ComfortableGrid,
    MR.strings.action_display_cover_only_grid to LibraryDisplayMode.CoverOnlyGrid,
    MR.strings.action_display_list to LibraryDisplayMode.List,
)

@Composable
private fun ColumnScope.DisplayPage(
    viewModel: LibrarySettingsViewModel,
) {
    val displayMode by viewModel.libraryPreferences.displayMode.collectAsState()
    GlassSectionLabel(stringResource(MR.strings.library_filter_group_display))
    GlassRowGroup {
        displayModes.forEachIndexed { index, (titleRes, mode) ->
            if (index > 0) RowDivider()
            GlassOptionRow(
                title = stringResource(titleRes),
                checked = displayMode == mode,
                onClick = { viewModel.setDisplayMode(mode) },
            )
        }
    }

    if (displayMode != LibraryDisplayMode.List) {
        val configuration = LocalConfiguration.current
        val columnPreference = remember {
            if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                viewModel.libraryPreferences.landscapeColumns
            } else {
                viewModel.libraryPreferences.portraitColumns
            }
        }
        val columns by columnPreference.collectAsState()
        Spacer(Modifier.height(8.dp))
        SliderItem(
            value = columns,
            valueRange = 0..10,
            label = stringResource(MR.strings.pref_library_columns),
            valueString = if (columns > 0) {
                columns.toString()
            } else {
                stringResource(MR.strings.label_auto)
            },
            onChange = columnPreference::set,
            pillColor = LocalGlassTokens.current.insetStrong,
        )
    }

    GlassSectionLabel(stringResource(MR.strings.library_filter_group_badges))
    GlassRowGroup {
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_download_badge),
            preference = viewModel.libraryPreferences.downloadBadge,
            subtitle = stringResource(MR.strings.library_badge_download_subtitle),
        )
        RowDivider()
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_unread_badge),
            preference = viewModel.libraryPreferences.unreadBadge,
            subtitle = stringResource(MR.strings.library_badge_unread_subtitle),
        )
        RowDivider()
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_local_badge),
            preference = viewModel.libraryPreferences.localBadge,
        )
        RowDivider()
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_language_badge),
            preference = viewModel.libraryPreferences.languageBadge,
        )
        RowDivider()
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_show_continue_reading_button),
            preference = viewModel.libraryPreferences.showContinueReadingButton,
        )
    }

    GlassSectionLabel(stringResource(MR.strings.library_filter_group_tabs))
    GlassRowGroup {
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_show_tabs),
            preference = viewModel.libraryPreferences.categoryTabs,
        )
        RowDivider()
        CheckPreferenceRow(
            label = stringResource(MR.strings.action_display_show_number_of_items),
            preference = viewModel.libraryPreferences.categoryNumberOfItems,
        )
    }
    Spacer(Modifier.height(8.dp))
}
