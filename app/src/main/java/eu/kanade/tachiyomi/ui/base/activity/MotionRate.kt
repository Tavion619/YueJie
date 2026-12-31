package eu.kanade.tachiyomi.ui.base.activity

import android.os.Build
import android.os.PowerManager
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

internal class MotionDemand(private val apply: (Boolean) -> Unit) {
    private val active = mutableSetOf<Any>()
    fun set(source: Any, moving: Boolean) {
        val before = active.isNotEmpty()
        if (moving) active.add(source) else active.remove(source)
        if (before != active.isNotEmpty()) apply(!before)
    }

    fun reset() {
        if (active.isNotEmpty()) {
            active.clear()
            apply(false)
        }
    }
}

internal class MotionRate(private val activity: BaseActivity) {
    private val pulse = Any()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { demand.set(pulse, false) }
    private var previous: Float? = null
    private val demand = MotionDemand { high ->
        if (Build.VERSION.SDK_INT >= 35) {
            val view = activity.window.decorView
            if (high) {
                previous = view.requestedFrameRate
                view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            } else {
                previous?.let { view.requestedFrameRate = it }
                previous = null
            }
        }
    }

    fun set(source: Any, moving: Boolean) {
        if (Build.VERSION.SDK_INT < 35) return
        if (moving &&
            (
                !activity.hasWindowFocus() ||
                    !activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                )
        ) {
            return
        }
        if (moving && activity.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return reset()
        demand.set(source, moving)
    }

    // One trailing callback covers press feedback and hand-off to a fling, never a frame loop.
    private var lastInput = -100L
    fun input() {
        if (Build.VERSION.SDK_INT < 35) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastInput < 60L) return
        lastInput = now
        set(pulse, true)
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, 240L)
    }

    fun reset() {
        lastInput = -100L
        handler.removeCallbacks(expire)
        demand.reset()
    }
}

@Composable
internal fun MotionHint(moving: Boolean) {
    if (!moving) return
    val activity = androidx.activity.compose.LocalActivity.current as? BaseActivity ?: return
    DisposableEffect(activity) {
        val token = Any()
        activity.motion.set(token, true)
        onDispose { activity.motion.set(token, false) }
    }
}
