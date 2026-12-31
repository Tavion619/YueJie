package eu.kanade.presentation.reader.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import eu.kanade.presentation.glass.GlassDepth
import eu.kanade.presentation.glass.LocalGlassTokens
import eu.kanade.presentation.glass.glassPanel
import eu.kanade.presentation.glass.softGlassGlow
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsViewModel
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderSettingsDialog(
    onDismissRequest: () -> Unit,
    onShowMenus: () -> Unit,
    onHideMenus: () -> Unit,
    viewModel: ReaderSettingsViewModel,
    bookSettings: @Composable () -> Unit = {},
) {
    val tokens = LocalGlassTokens.current
    val tabTitles = listOf(
        stringResource(MR.strings.pref_category_reading_mode),
        stringResource(MR.strings.pref_category_general),
        stringResource(MR.strings.custom_filter),
    )
    val pagerState = rememberPagerState { tabTitles.size }
    val scope = rememberCoroutineScope()
    val sheetShape = remember { ContinuousRoundedCornerShape(30.dp, 30.dp, 0.dp, 0.dp) }
    val close: () -> Unit = {
        onDismissRequest()
        onShowMenus()
    }

    BoxWithConstraints {
        val maxSheetHeight = maxHeight * 0.82f
        Dialog(
            onDismissRequest = close,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage == 2) {
                    window?.setDimAmount(0f)
                    onHideMenus()
                } else {
                    window?.setDimAmount(0.5f)
                    onShowMenus()
                }
            }
            // Follow the app's glass tokens + content color so the sheet and every settings item
            // (heading, checkbox, slider, chip labels) are readable in both light and dark theme.
            CompositionLocalProvider(
                LocalGlassTokens provides tokens,
                LocalContentColor provides tokens.ink,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxSheetHeight)
                            .glassPanel(shape = sheetShape, depth = GlassDepth.HERO)
                            .softGlassGlow(shape = sheetShape, strength = 0.55f, thickness = 0f),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 40.dp, height = 4.dp)
                                    .clip(ContinuousRoundedCornerShape(50))
                                    .background(tokens.ink3.copy(alpha = 0.40f)),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(MR.strings.reader_settings_title),
                                color = tokens.ink,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.3).sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(MR.strings.action_done),
                                color = tokens.accent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(ContinuousRoundedCornerShape(12.dp))
                                    .clickable(onClick = close)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                        SettingsSegmentedTabs(
                            items = tabTitles,
                            selectedIndex = pagerState.currentPage,
                            onSelected = { scope.launch { pagerState.animateScrollToPage(it) } },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.animateContentSize(),
                            verticalAlignment = Alignment.Top,
                        ) { page ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .navigationBarsPadding()
                                    .padding(bottom = 12.dp),
                            ) {
                                when (page) {
                                    0 -> ReadingModePage(viewModel)
                                    1 -> {
                                        bookSettings()
                                        GeneralPage(viewModel)
                                    }
                                    2 -> ColorFilterPage(viewModel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSegmentedTabs(
    items: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalGlassTokens.current
    val shape = remember { ContinuousRoundedCornerShape(50) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(tokens.insetStrong)
            .border(1.dp, tokens.insetStroke, shape)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    listOf(
                                        tokens.primaryFrom.copy(alpha = 0.30f),
                                        tokens.primaryTo.copy(alpha = 0.22f),
                                    ),
                                ),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelected(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    color = if (selected) tokens.accent else tokens.ink2,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
