package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabNavigator
import eu.kanade.presentation.glass.GlassDock
import eu.kanade.presentation.glass.GlassDockItem
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.isTabletUi
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.more.MoreTab
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import mihon.app.di.appGraph

internal val DockClearance: androidx.compose.ui.unit.Dp
    @Composable get() {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        return 78.dp + 12.dp * (scale - 1f).coerceIn(0f, 1f)
    }

object HomeScreen : Screen() {

    private val librarySearchEvent = Channel<String>()
    private val openTabEvent = Channel<Tab>()
    private val showBottomNavEvent = Channel<Boolean>()

    @Suppress("ConstPropertyName")
    private const val TabNavigatorKey = "HomeTabs"

    @Suppress("ConstPropertyName")
    private const val TabSlideDurationMillis = 175

    private val TABS = listOf(
        LibraryTab,
        HistoryTab,
        MoreTab,
    )

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        TabNavigator(
            tab = LibraryTab,
            key = TabNavigatorKey,
        ) { tabNavigator ->
            CompositionLocalProvider(LocalNavigator provides navigator) {
                val tabletUi = isTabletUi()
                val dockVisible by produceState(initialValue = true) {
                    showBottomNavEvent.receiveAsFlow().collectLatest { value = it }
                }
                val visibility by animateFloatAsState(
                    targetValue = if (dockVisible) 1f else 0f,
                    animationSpec = tween(220),
                    label = "dockVisibility",
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                val updateBadgeCount by produceState(initialValue = 0) {
                    val graph = context.appGraph
                    combine(
                        graph.libraryPreferences.newShowUpdatesCount.changes(),
                        graph.libraryPreferences.newUpdatesCount.changes(),
                    ) { show, count -> if (show) count else 0 }
                        .collectLatest { value = it }
                }
                val dockItems = TABS.map { tab ->
                    GlassDockItem(
                        label = tab.options.title,
                        icon = tab.options.icon!!,
                        badge = if (tab == LibraryTab) updateBadgeCount else 0,
                    )
                }

                // Only mount tabs needed by the slide. Keep visited tabs warm within Home.
                val currentTab = tabNavigator.current
                val currentIndex = TABS.indexOf(currentTab).coerceAtLeast(0)
                val tabPosition = remember { Animatable(currentIndex.toFloat()) }
                LaunchedEffect(currentIndex) {
                    if (tabPosition.value != currentIndex.toFloat()) {
                        tabPosition.animateTo(
                            targetValue = currentIndex.toFloat(),
                            animationSpec = tween(
                                durationMillis = TabSlideDurationMillis,
                                easing = EaseOut,
                            ),
                        )
                    }
                }
                val mounted = remember { androidx.compose.runtime.mutableStateOf(currentIndex..currentIndex) }
                val visibleRange = minOf(mounted.value.first, currentIndex)..maxOf(mounted.value.last, currentIndex)
                androidx.compose.runtime.SideEffect { mounted.value = visibleRange }
                eu.kanade.tachiyomi.ui.base.activity.MotionHint(tabPosition.isRunning)
                val showDock by remember { androidx.compose.runtime.derivedStateOf { visibility > 0.01f } }
                Box(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds(),
                    ) {
                        TABS.forEachIndexed { index, tab ->
                            if (index !in visibleRange) return@forEachIndexed
                            key(tab) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            translationX = (index - tabPosition.value) * size.width
                                        },
                                ) {
                                    tabNavigator.saveableState(key = "currentTab", tab) {
                                        tab.Content()
                                    }
                                }
                            }
                        }
                    }

                    if (showDock) {
                        // Animate only the dock's own bounds instead of a full-screen layer.
                        GlassDock(
                            items = dockItems,
                            selectedIndex = TABS.indexOf(tabNavigator.current).coerceAtLeast(0),
                            onSelected = { index -> tabNavigator.current = TABS[index] },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .wrapContentSize()
                                .graphicsLayer {
                                    alpha = visibility
                                    translationY = (1f - visibility) * 80f
                                }
                                .padding(
                                    start = if (tabletUi) 240.dp else 14.dp,
                                    end = 14.dp,
                                    bottom = 18.dp,
                                ),
                        )
                    }
                }
            }

            val goToLibraryTab = { tabNavigator.current = LibraryTab }

            BackHandler(
                enabled = navigator.lastItem == HomeScreen && tabNavigator.current != LibraryTab,
                onBack = goToLibraryTab,
            )

            LaunchedEffect(Unit) {
                launch {
                    librarySearchEvent.receiveAsFlow().collectLatest {
                        goToLibraryTab()
                        LibraryTab.search(it)
                    }
                }
                launch {
                    openTabEvent.receiveAsFlow().collectLatest {
                        tabNavigator.current = when (it) {
                            is Tab.Library -> LibraryTab
                            Tab.Updates -> HistoryTab
                            Tab.History -> HistoryTab
                            is Tab.More -> MoreTab
                        }

                        if (it is Tab.Library && it.mangaIdToOpen != null) {
                            navigator.push(MangaScreen(it.mangaIdToOpen))
                        }
                        if (it is Tab.More && it.toDownloads) {
                            navigator.push(DownloadQueueScreen)
                        }
                    }
                }
            }
        }
    }

    suspend fun search(query: String) {
        librarySearchEvent.send(query)
    }

    suspend fun openTab(tab: Tab) {
        openTabEvent.send(tab)
    }

    suspend fun showBottomNav(show: Boolean) {
        showBottomNavEvent.send(show)
    }

    sealed interface Tab {
        data class Library(val mangaIdToOpen: Long? = null) : Tab
        data object Updates : Tab
        data object History : Tab
        data class More(val toDownloads: Boolean) : Tab
    }
}
