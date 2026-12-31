package eu.kanade.tachiyomi.ui.reader.epub

import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.OverScroller
import androidx.viewpager.widget.ViewPager
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lay out the two already rendered Readium pages around one continuous vertical coordinate. */
internal class ChapterStrip(private val root: View, private val onMotion: (Boolean) -> Unit = {}) {
    private var inMotion = false
    private fun moving(value: Boolean) {
        if (inMotion == value) return
        inMotion = value
        onMotion(value)
    }
    private val config = ViewConfiguration.get(root.context)
    private val scroller = OverScroller(root.context)
    private var velocity: VelocityTracker? = null
    private var pager: ViewPager? = null
    private var active: View? = null
    private var neighbor: View? = null
    private var offset = 0
    private var lastY = 0f
    private var x = 0f
    private var y = 0f
    private var dragging = false
    private var eligible = false
    private var previous = 0
    private var carry = 0
    private var expected = -1
    private var armed = false

    // During landing, keep a single absolute target in physical pixels. Submit it in renderer
    // order rather than racing native scrollBy against Chromium's pending scroll commits.
    private var landing: WebView? = null
    private var targetY = 0
    private var queued = false
    private val commit = Runnable {
        queued = false
        landing?.let { submit(it) }
    }

    @Suppress("DEPRECATION")
    private fun submit(web: WebView) {
        if (web.scale <= 0f || !web.isAttachedToWindow || pager?.currentItem != expected) return
        web.evaluateJavascript("document.scrollingElement.scrollTop=${targetY / web.scale};void 0", null)
    }
    private val releaseLanding = Runnable { clearLanding() }

    private fun clearLanding() {
        root.removeCallbacks(releaseLanding)
        if (queued) root.removeCallbacks(commit)
        queued = false
        landing = null
    }

    private fun land(web: WebView, y: Int) {
        clearLanding()
        // Only the chapter start has an exact absolute origin. Keep reverse landings native.
        if (y != 0) return
        landing = web
        targetY = 0
        settleLanding()
    }

    private fun settleLanding() {
        root.removeCallbacks(releaseLanding)
        root.postDelayed(releaseLanding, 400L)
    }

    @Suppress("DEPRECATION")
    private fun advanceLanding(web: WebView, distance: Int): Int {
        val limit = end(web)
        val scale = web.scale
        // Approximate extent is only used to leave the landing zone early. Native scrolling
        // still decides where the far edge really is, including for short chapters.
        val dest = targetY + distance
        val nearFarEdge = dest > limit - web.height / 3
        if (limit < web.height || scale <= 0f || nearFarEdge) {
            val pending = targetY - web.scrollY
            clearLanding()
            return distance + pending
        }
        targetY = dest.coerceAtLeast(0)
        if (dest != targetY) {
            submit(web)
        } else if (!queued) {
            queued = true
            root.postOnAnimation(commit)
        }
        settleLanding()
        return dest - targetY
    }

    private val tick = object : Runnable {
        override fun run() {
            armed = false
            if (!root.isAttachedToWindow || !root.hasWindowFocus()) return stop()
            val moving = scroller.computeScrollOffset()
            val now = scroller.currY
            val delta = if (moving) now - previous else 0
            previous = now
            if (carry != 0 || delta != 0) move(delta)
            if (moving && !scroller.isFinished) schedule() else moving(false)
        }
    }

    private fun schedule() {
        if (!armed) {
            moving(true)
            armed = true
            root.postOnAnimation(tick)
        }
    }

    private fun stop() {
        moving(false)
        root.removeCallbacks(tick)
        armed = false
        scroller.forceFinished(true)
        carry = 0
    }

    private fun unstack() {
        active?.translationY = 0f
        neighbor?.let {
            it.translationX = 0f
            it.translationY = 0f
        }
        neighbor = null
        offset = 0
    }

    fun reset() {
        clearLanding()
        stop()
        unstack()
        active = null
        pager = null
        eligible = false
        dragging = false
        velocity?.recycle()
        velocity = null
    }

    private fun find(view: View, type: Class<*>): View? {
        if (type.isInstance(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) find(view.getChildAt(i), type)?.let { return it }
        }
        return null
    }

    private fun rowAt(p: ViewPager, left: Int): View? = (0 until p.childCount).asSequence()
        .map { p.getChildAt(it) }
        .firstOrNull { it.left == left && it.width > 0 && it.height > 0 && it.visibility == View.VISIBLE }

    @Suppress("DEPRECATION")
    private fun end(page: WebView) = (page.contentHeight * page.scale).roundToInt().minus(page.height).coerceAtLeast(0)

    private fun move(distance: Int) {
        val p = pager ?: return
        val row = active ?: return
        if (p.currentItem != expected || row.parent !== p || row.height <= 0 || row.left != p.scrollX) {
            reset()
            return
        }
        val web = find(row, WebView::class.java) as? WebView ?: return
        var dy = distance + carry
        carry = 0
        if (offset != 0 && (offset + dy).toLong() * offset <= 0) {
            // Finish the translated part and apply the remaining distance in this same frame.
            val edge = if (offset < 0) 0 else web.scrollY
            dy += offset
            land(web, edge)
            unstack()
        }
        if (dy == 0) return
        if (offset == 0 && landing === web) {
            dy = advanceLanding(web, dy)
            if (dy == 0) return
        }
        if (offset == 0 && landing == null) {
            val before = web.scrollY
            val sign = if (dy > 0) 1 else -1
            if (web.canScrollVertically(sign)) {
                web.scrollBy(0, dy)
                val used = ((web.scrollY - before) * sign).coerceIn(0, abs(dy))
                dy -= used * sign
                if (dy == 0 || web.canScrollVertically(sign)) return
            }
        }
        clearLanding()
        val dir = if (offset + dy > 0) 1 else -1
        val index = expected + dir
        if (index !in 0 until (p.adapter?.count ?: 0)) {
            stop()
            return
        }
        val other = neighbor ?: rowAt(p, row.left + dir * (row.width + p.pageMargin)) ?: return
        if (other.parent !== p || other.height != row.height) return
        val next = find(other, WebView::class.java) as? WebView ?: return
        if (neighbor == null) {
            if (next.height <= 0 || (dir < 0 && next.contentHeight <= 0)) return
            if (dir > 0) {
                next.scrollTo(0, 0)
            } else {
                next.evaluateJavascript(
                    "document.scrollingElement.scrollTop=document.scrollingElement.scrollHeight;void 0",
                    null,
                )
            }
            neighbor = other
        }
        val total = offset + dy
        offset = total.coerceIn(-row.height, row.height)
        other.translationX = (row.left - other.left).toFloat()
        row.translationY = -offset.toFloat()
        other.translationY = (dir * row.height - offset).toFloat()
        // Transfer ownership while both pages are still pinned at their native edges.
        // Rebase the same seam onto the new owner. The gap between the two thresholds
        // prevents repeated selection when a finger reverses close to the middle.
        if (abs(offset) < row.height * 2 / 3 || p.isInLayout || p.isFakeDragging) return
        val remaining = total - offset
        val rebased = offset - dir * row.height
        p.setCurrentItem(index, false)
        if (p.currentItem != index || other.parent !== p || row.parent !== p) {
            reset()
            return
        }
        other.translationX = 0f
        other.translationY = -rebased.toFloat()
        row.translationX = (other.left - row.left).toFloat()
        row.translationY = -offset.toFloat()
        active = other
        neighbor = row
        expected = index
        offset = rebased
        if (offset == 0) {
            land(next, if (dir > 0) 0 else next.scrollY)
            unstack()
        }
        if (remaining != 0) {
            carry = remaining
            schedule()
        }
    }

    fun pauseMotion() = stop()

    fun visibleScreen(): Double? {
        if (offset != 0 || landing != null) return null
        val p = find(root, ViewPager::class.java) as? ViewPager ?: return null
        val row = rowAt(p, p.scrollX) ?: return null
        val web = find(row, WebView::class.java) as? WebView ?: return null
        if (web.height <= 0 || web.isInLayout) return null
        return web.scrollY.toDouble() / web.height
    }

    fun seam(): Pair<Int, Float>? {
        val p = pager ?: return null
        val row = active ?: return null
        if (neighbor == null || offset == 0 || expected != p.currentItem || row.height < 1) return null
        val start = if (offset > 0) expected else expected - 1
        val gap = if (offset > 0) row.height - offset else -offset
        return start to gap.toFloat() / row.height
    }

    fun restoreSeam(owner: Int, index: Int, ratio: Float): Boolean {
        val p = find(root, ViewPager::class.java) as? ViewPager ?: return false
        if (p.currentItem != owner || p.isInLayout || offset != 0) return false
        val row = rowAt(p, p.scrollX) ?: return false
        val dir = if (owner == index) 1 else -1
        val other = rowAt(p, row.left + dir * (row.width + p.pageMargin)) ?: return false
        val web = find(row, WebView::class.java) as? WebView ?: return false
        val next = find(other, WebView::class.java) as? WebView ?: return false
        if (web.contentHeight <= 0 || next.contentHeight <= 0 || row.height != other.height) return false
        if (web.canScrollVertically(dir)) return false
        pager = p
        expected = owner
        active = row
        val delta = ((if (dir > 0) 1f - ratio else -ratio) * row.height).roundToInt()
        move(delta)
        return true
    }

    fun advance(pixels: Int): Boolean {
        val p = find(root, ViewPager::class.java) as? ViewPager ?: return false
        if (p.currentItem != expected || active?.parent !== p) {
            reset()
            pager = p
            expected = p.currentItem
            active = rowAt(p, p.scrollX) ?: return false
        }
        val web = find(active ?: return false, WebView::class.java) as? WebView ?: return false
        if (offset == 0 && expected == (p.adapter?.count ?: 0) - 1 && !web.canScrollVertically(1)) return false
        move(pixels)
        return true
    }

    private var blocked = false

    fun touch(event: MotionEvent, cancelNative: (MotionEvent) -> Unit): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            blocked = false
            eligible = false
            stop()
            dragging = false
            x = event.x
            y = event.y
            lastY = y
            val p = find(root, ViewPager::class.java) as? ViewPager ?: return false
            val bounds = android.graphics.Rect()
            if (!p.getGlobalVisibleRect(bounds) ||
                !bounds.contains(event.rawX.toInt(), event.rawY.toInt())
            ) {
                return false
            }
            if (pager !== p || expected != p.currentItem || active?.parent !== p) reset()
            pager = p
            expected = p.currentItem
            active = rowAt(p, p.scrollX) ?: return false
            velocity?.recycle()
            velocity = VelocityTracker.obtain()
            eligible = true
        }
        if (blocked) return true
        if (!eligible) return false
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_CANCEL -> {
                eligible = false
                return dragging
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> {
                val multi = event.pointerCount > 1
                if (!dragging) {
                    val dy = abs(event.y - y)
                    val dx = abs(event.x - x)
                    if (!multi && maxOf(dx, dy) <= config.scaledTouchSlop) return false
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    cancelNative(cancel)
                    cancel.recycle()
                    // Lock direction for the entire gesture, including the release velocity.
                    blocked = dx >= dy
                }
                if (blocked || multi) {
                    blocked = true
                    eligible = false
                    dragging = false
                    return true
                }
                dragging = true
                val delta = (lastY - event.y).roundToInt()
                lastY -= delta
                move(delta)
                return true
            }
            MotionEvent.ACTION_UP -> {
                eligible = false
                if (!dragging) return false
                dragging = false
                velocity?.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
                val speed = -(velocity?.yVelocity ?: 0f).roundToInt()
                if (abs(speed) >= config.scaledMinimumFlingVelocity) {
                    previous = 0
                    scroller.fling(0, 0, 0, speed, 0, 0, -1000000, 1000000)
                    schedule()
                }
                return true
            }
        }
        return false
    }
}
