package eu.kanade.tachiyomi.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect

// Main-thread only. A lookup completed after leaving its screen must not start an Activity.
internal class ReaderLaunchGate {
    private var resumed = false
    private var pending: Any? = null

    fun resume() {
        resumed = true
    }

    fun pause() {
        resumed = false
        pending = null
    }

    fun begin(): Any? {
        if (!resumed || pending != null) return null
        return Any().also { pending = it }
    }

    fun owns(ticket: Any) = resumed && pending === ticket

    fun cancel(ticket: Any) {
        if (owns(ticket)) pending = null
    }

    fun launch(action: () -> Unit) {
        val ticket = begin() ?: return
        try {
            action()
        } catch (e: Exception) {
            cancel(ticket)
            throw e
        }
    }
}

@Composable
internal fun rememberReaderLaunchGate(): ReaderLaunchGate {
    val gate = remember { ReaderLaunchGate() }
    LifecycleResumeEffect(gate) {
        gate.resume()
        onPauseOrDispose { gate.pause() }
    }
    return gate
}
