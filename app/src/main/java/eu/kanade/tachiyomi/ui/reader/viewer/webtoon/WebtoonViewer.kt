package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.graphics.PointF
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.core.app.ActivityCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.WebtoonLayoutManager
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.viewer.Viewer
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerNavigation.NavigationRegion
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import kotlin.math.max
import kotlin.math.min

/**
 * Implementation of a [Viewer] to display pages with a [RecyclerView].
 */
class WebtoonViewer(val activity: ReaderActivity, val isContinuous: Boolean = true) : Viewer {

    val graph by lazy { activity.appGraph }
    val downloadManager by lazy { graph.downloadManager }
    val readerPreferences by lazy { graph.readerPreferences }

    private val scope = MainScope()

    /**
     * Recycler view used by this viewer.
     */
    val recycler = WebtoonRecyclerView(activity)

    /**
     * Frame containing the recycler view.
     */
    private val frame = WebtoonFrame(activity)

    /**
     * Distance to scroll when the user taps on one side of the recycler view.
     */
    private val scrollDistance = activity.resources.displayMetrics.heightPixels * 3 / 4

    /**
     * Layout manager of the recycler view.
     */
    private val layoutManager = WebtoonLayoutManager(activity, scrollDistance)

    /**
     * Configuration used by this viewer, like allow taps, or crop image borders.
     */
    val config = WebtoonConfig(scope, readerPreferences)

    /**
     * Adapter of the recycler view.
     */
    private val adapter = WebtoonAdapter(this)

    /**
     * Currently active item. It can be a chapter page or a chapter transition.
     */
    private var currentPage: Any? = null

    private val positions by lazy { activity.getSharedPreferences("webtoon-viewport", 0) }
    private fun positionKey(page: ReaderPage) = "${page.chapter.chapter.mangaId}:${page.chapter.chapter.id}"
    private var pendingAnchor: ReaderPage? = null
    private var pendingTop = 0

    internal fun saveViewport() {
        if (!activity.viewModel.canRememberPosition || pendingAnchor != null) return
        val page = when (val selected = currentPage) {
            is ReaderPage -> selected
            is ChapterTransition.Next -> selected.from.pages?.lastOrNull()
            is ChapterTransition.Prev -> selected.from.pages?.firstOrNull()
            else -> null
        } ?: return
        val child = layoutManager.findViewByPosition(adapter.items.indexOf(page)) ?: return
        if (child.height <= 0 || child.bottom <= 0 || child.top >= recycler.height) return
        if ((recycler.getChildViewHolder(child) as? WebtoonPageHolder)?.loading != false) return
        activity.viewModel.pageDisplayed(page)
        val key = positionKey(page)
        positions.edit().putInt(key, page.index).putInt("$key.top", child.top)
            .putInt("$key.width", recycler.width).putInt("$key.height", recycler.height).apply()
    }

    private fun confirmVisible(page: ReaderPage) {
        recycler.postOnAnimation {
            if (currentPage !== page || !recycler.isShown) return@postOnAnimation
            val child = layoutManager.findViewByPosition(adapter.items.indexOf(page)) ?: return@postOnAnimation
            val holder = recycler.getChildViewHolder(child) as? WebtoonPageHolder ?: return@postOnAnimation
            if (holder.displays(page) && child.getGlobalVisibleRect(android.graphics.Rect())) {
                activity.viewModel.pageDisplayed(page)
            }
        }
    }

    internal fun imageReady(page: ReaderPage) {
        if (currentPage === page) confirmVisible(page)
        if (pendingAnchor !== page) return
        // Decode callbacks precede layout. Keep the anchor while neighbouring placeholders shrink.
        val key = positionKey(page)
        var corrections = 0
        val listener = object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (pendingAnchor !== page || recycler.width != positions.getInt("$key.width", 0) ||
                    recycler.height != positions.getInt("$key.height", 0)
                ) {
                    return finish()
                }
                val pos = adapter.items.indexOf(page)
                if (pos < 0) return finish()
                val child = layoutManager.findViewByPosition(pos)
                val top = if (child == null) {
                    pendingTop
                } else {
                    pendingTop.coerceIn(
                        1 - child.height.coerceAtLeast(1),
                        recycler.height - 1,
                    )
                }
                if (child?.top != top) {
                    if (++corrections > 4) return finish()
                    layoutManager.scrollToPositionWithOffset(pos, top)
                    return false
                }
                for (i in 0 until recycler.childCount) {
                    val view = recycler.getChildAt(i)
                    if (view.top >= recycler.height) break
                    if ((recycler.getChildViewHolder(view) as? WebtoonPageHolder)?.loading == true) return true
                }
                return finish()
            }

            fun finish(): Boolean {
                recycler.viewTreeObserver.removeOnPreDrawListener(this)
                if (pendingAnchor === page) {
                    pendingAnchor = null
                    recycler.post { onScrolled() }
                }
                return true
            }
        }
        recycler.viewTreeObserver.addOnPreDrawListener(listener)
        recycler.postDelayed({ listener.finish() }, 4000)
    }

    private val threshold: Int by lazy { readerPreferences.readerHideThreshold.get().threshold }

    init {
        // Read the stored value directly: the config's flow collectors emit asynchronously, so
        // config.sidePadding may still hold its default when the viewer is first built.
        recycler.sidePaddingPercent = readerPreferences.webtoonSidePadding.get()
        recycler.setItemViewCacheSize(RECYCLER_VIEW_CACHE_SIZE)
        recycler.isVisible = false // Don't let the recycler layout yet
        recycler.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        recycler.isFocusable = false
        recycler.itemAnimator = null
        recycler.layoutManager = layoutManager
        recycler.adapter = adapter
        recycler.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) pendingAnchor = null
                return false
            }
        })
        recycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    activity.motion.set(this@WebtoonViewer, newState != RecyclerView.SCROLL_STATE_IDLE)
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) saveViewport()
                }

                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    onScrolled()

                    if ((dy > threshold || dy < -threshold) && activity.viewModel.state.value.menuVisible) {
                        activity.hideMenu()
                    }

                    if (dy < 0) {
                        val firstIndex = layoutManager.findFirstVisibleItemPosition()
                        val firstItem = adapter.items.getOrNull(firstIndex)
                        if (firstItem is ChapterTransition.Prev && firstItem.to != null) {
                            activity.requestPreloadChapter(firstItem.to)
                        }
                    }

                    val lastIndex = layoutManager.findLastEndVisibleItemPosition()
                    val lastItem = adapter.items.getOrNull(lastIndex)
                    if (lastItem is ChapterTransition.Next && lastItem.to == null) {
                        activity.showMenu()
                    }
                }
            },
        )
        recycler.tapListener = { event ->
            val viewPosition = IntArray(2)
            recycler.getLocationOnScreen(viewPosition)
            val viewPositionRelativeToWindow = IntArray(2)
            recycler.getLocationInWindow(viewPositionRelativeToWindow)
            val pos = PointF(
                (event.rawX - viewPosition[0] + viewPositionRelativeToWindow[0]) / recycler.width,
                (event.rawY - viewPosition[1] + viewPositionRelativeToWindow[1]) / recycler.originalHeight,
            )
            when (config.navigator.getAction(pos)) {
                NavigationRegion.MENU -> activity.toggleMenu()
                NavigationRegion.NEXT, NavigationRegion.RIGHT -> scrollDown()
                NavigationRegion.PREV, NavigationRegion.LEFT -> scrollUp()
            }
        }
        recycler.longTapListener = f@{ event ->
            if (activity.viewModel.state.value.menuVisible || config.longTapEnabled) {
                val child = recycler.findChildViewUnder(event.x, event.y)
                if (child != null) {
                    val position = recycler.getChildAdapterPosition(child)
                    val item = adapter.items.getOrNull(position)
                    if (item is ReaderPage) {
                        activity.onPageLongTap(item)
                        return@f true
                    }
                }
            }
            false
        }

        config.imagePropertyChangedListener = {
            recycler.sidePaddingPercent = config.sidePadding
            refreshAdapter()
        }

        config.themeChangedListener = {
            ActivityCompat.recreate(activity)
        }

        config.doubleTapZoomChangedListener = {
            frame.doubleTapZoom = it
        }

        config.zoomPropertyChangedListener = {
            frame.zoomOutDisabled = it
        }

        config.navigationModeChangedListener = {
            val overlay = activity.binding.navigationOverlay
            overlay.setNavigation(config.navigator)
            if (activity.consumeNavigationOverlayPrompt() && config.showNavigationOverlay) {
                overlay.show()
            }
        }

        frame.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        frame.addView(recycler)

        // These two preferences are only forwarded to the frame through change listeners above;
        // without applying the stored values here, a saved "double tap zoom off" or
        // "disable zoom out" would be ignored until the user toggles it again.
        frame.doubleTapZoom = readerPreferences.webtoonDoubleTapZoomEnabled.get()
        frame.zoomOutDisabled = readerPreferences.webtoonDisableZoomOut.get()
    }

    private fun checkAllowPreload(page: ReaderPage?): Boolean {
        // Page is transition page - preload allowed
        page ?: return true

        // Initial opening - preload allowed
        currentPage ?: return true

        val nextItem = adapter.items.getOrNull(adapter.items.size - 1)
        val nextChapter = (nextItem as? ChapterTransition.Next)?.to ?: (nextItem as? ReaderPage)?.chapter

        // Allow preload for
        // 1. Going between pages of same chapter
        // 2. Next chapter page
        return when (page.chapter) {
            (currentPage as? ReaderPage)?.chapter -> true
            nextChapter -> true
            else -> false
        }
    }

    /**
     * Returns the view this viewer uses.
     */
    override fun getView(): View {
        return frame
    }

    /**
     * Destroys this viewer. Called when leaving the reader or swapping viewers.
     */
    override fun destroy() {
        activity.motion.set(this, false)
        super.destroy()
        scope.cancel()
    }

    /**
     * Called from the RecyclerView listener when a [page] is marked as active. It notifies the
     * activity of the change and requests the preload of the next chapter if this is the last page.
     */
    private var lastTurn = 0L

    private fun onPageSelected(page: ReaderPage, allowPreload: Boolean) {
        val pages = page.chapter.pages ?: return
        logcat { "onPageSelected: ${page.number}/${pages.size}" }
        activity.onPageSelected(page)
        confirmVisible(page)

        val now = android.os.SystemClock.uptimeMillis()
        val fast = lastTurn > 0 && now - lastTurn < 450 && recycler.scrollState != RecyclerView.SCROLL_STATE_IDLE
        lastTurn = now
        val ahead = if (fast &&
            activity.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == false
        ) {
            9
        } else {
            5
        }
        val inPreloadRange = pages.size - page.number < ahead
        if (inPreloadRange && allowPreload && page.chapter == adapter.currentChapter &&
            (activity.viewModel.canLoadAhead() || page.number == pages.size)
        ) {
            logcat { "Request preload next chapter because we're at page ${page.number} of ${pages.size}" }
            val nextItem = adapter.items.getOrNull(adapter.items.size - 1)
            val transitionChapter = (nextItem as? ChapterTransition.Next)?.to ?: (nextItem as?ReaderPage)?.chapter
            if (transitionChapter != null) {
                logcat { "Requesting to preload chapter ${transitionChapter.chapter.chapterNumber}" }
                activity.requestPreloadChapter(transitionChapter)
            }
        }
    }

    /**
     * Called from the RecyclerView listener when a [transition] is marked as active. It request the
     * preload of the destination chapter of the transition.
     */
    private fun onTransitionSelected(transition: ChapterTransition) {
        logcat { "onTransitionSelected: $transition" }
        val toChapter = transition.to
        if (toChapter != null) {
            logcat { "Request preload destination chapter because we're on the transition" }
            activity.requestPreloadChapter(toChapter)
        }
    }

    /**
     * Tells this viewer to set the given [chapters] as active.
     */
    override fun setChapters(chapters: ViewerChapters) {
        val forceTransition = config.alwaysShowChapterTransition || currentPage is ChapterTransition
        adapter.setChapters(chapters, forceTransition)

        if (recycler.isGone) {
            logcat { "Recycler first layout" }
            val pages = chapters.currChapter.pages ?: return
            val target = pages[chapters.currChapter.requestedPage.coerceIn(0, pages.lastIndex)]
            val key = positionKey(target)
            if (activity.viewModel.canRememberPosition && positions.getInt(key, -1) == target.index) {
                pendingTop = positions.getInt("$key.top", 0)
                pendingAnchor = target
                // Wait for imageReady even on a slow connection. The correction budget starts at decode.
                scope.launch {
                    kotlinx.coroutines.delay(60000)
                    if (pendingAnchor === target) pendingAnchor = null
                }
            }
            moveToPage(target)
            recycler.isVisible = true
        }
    }

    /**
     * Tells this viewer to move to the given [page].
     */
    override fun moveToPage(page: ReaderPage) {
        val position = adapter.items.indexOf(page)
        if (position != -1) {
            if (pendingAnchor !== page) pendingAnchor = null
            val initialTop = if (pendingAnchor === page &&
                recycler.width == positions.getInt("${positionKey(page)}.width", 0) &&
                recycler.height == positions.getInt("${positionKey(page)}.height", 0)
            ) {
                pendingTop.coerceAtLeast(0)
            } else {
                0
            }
            layoutManager.scrollToPositionWithOffset(position, initialTop)
            if (layoutManager.findLastEndVisibleItemPosition() == -1) {
                onScrolled(pos = position)
            }
        } else {
            logcat { "Page $page not found in adapter" }
        }
    }

    fun onScrolled(pos: Int? = null) {
        val position = pos ?: layoutManager.findLastEndVisibleItemPosition()
        val item = pendingAnchor ?: adapter.items.getOrNull(position)
        val allowPreload = checkAllowPreload(item as? ReaderPage)
        if (item != null && currentPage != item) {
            currentPage = item
            when (item) {
                is ReaderPage -> onPageSelected(item, allowPreload)
                is ChapterTransition -> onTransitionSelected(item)
            }
        }
    }

    /**
     * Scrolls up by [scrollDistance].
     */
    private fun scrollUp() {
        pendingAnchor = null
        if (config.usePageTransitions) {
            recycler.smoothScrollBy(0, -scrollDistance)
        } else {
            recycler.scrollBy(0, -scrollDistance)
        }
    }

    /**
     * Scrolls down by [scrollDistance].
     */
    private fun scrollDown() {
        pendingAnchor = null
        if (config.usePageTransitions) {
            recycler.smoothScrollBy(0, scrollDistance)
        } else {
            recycler.scrollBy(0, scrollDistance)
        }
    }

    /**
     * Called from the containing activity when a key [event] is received. It should return true
     * if the event was handled, false otherwise.
     */
    override fun handleKeyEvent(event: KeyEvent): Boolean {
        val isUp = event.action == KeyEvent.ACTION_UP

        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (!config.volumeKeysEnabled || activity.viewModel.state.value.menuVisible) {
                    return false
                } else if (isUp) {
                    if (!config.volumeKeysInverted) scrollDown() else scrollUp()
                }
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (!config.volumeKeysEnabled || activity.viewModel.state.value.menuVisible) {
                    return false
                } else if (isUp) {
                    if (!config.volumeKeysInverted) scrollUp() else scrollDown()
                }
            }
            KeyEvent.KEYCODE_MENU -> if (isUp) activity.toggleMenu()

            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_PAGE_UP,
            -> if (isUp) scrollUp()

            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_PAGE_DOWN,
            -> if (isUp) scrollDown()
            else -> return false
        }
        return true
    }

    /**
     * Called from the containing activity when a generic motion [event] is received. It should
     * return true if the event was handled, false otherwise.
     */
    override fun handleGenericMotionEvent(event: MotionEvent): Boolean {
        return false
    }

    /**
     * Notifies adapter of changes around the current page to trigger a relayout in the recycler.
     * Used when an image configuration is changed.
     */
    private fun refreshAdapter() {
        val position = layoutManager.findLastEndVisibleItemPosition()
        adapter.refresh()
        adapter.notifyItemRangeChanged(
            max(0, position - 3),
            min(position + 3, adapter.itemCount - 1),
        )
    }
}

// Double the cache size to reduce rebinds/recycles incurred by the extra layout space on scroll direction changes
private const val RECYCLER_VIEW_CACHE_SIZE = 4
