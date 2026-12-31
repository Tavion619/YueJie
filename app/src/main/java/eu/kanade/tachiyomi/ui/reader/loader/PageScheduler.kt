package eu.kanade.tachiyomi.ui.reader.loader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// One budget across adjacent chapters. Never interrupt an active cache write.
internal class PageScheduler {
    private class Ticket(val key: Any, var background: Boolean) {
        val ready = CompletableDeferred<Boolean>()
        var admitted = false
    }

    private val waiting = mutableListOf<Ticket>()
    private var active = 0
    private var speculative = 0

    // The loader may expose a lazy job before its coroutine enters the queue.
    internal class Priority(var background: Boolean)

    @Synchronized
    fun promote(key: Any, priority: Priority? = null) {
        priority?.background = false
        waiting.firstOrNull { it.key === key }?.background = false
        dispatch()
    }

    @Synchronized
    fun retire(stale: (Any) -> Boolean) {
        val old = waiting.filter { it.background && stale(it.key) }
        waiting.removeAll(old.toSet())
        old.forEach { it.ready.complete(false) }
    }

    private fun dispatch() {
        while (active < 5) {
            val next = waiting.firstOrNull { !it.background }
                ?: waiting.firstOrNull()?.takeIf { speculative < 3 } ?: return
            waiting.remove(next)
            next.admitted = true
            active++
            if (next.background) speculative++
            next.ready.complete(true)
        }
    }

    suspend fun run(key: Any, background: Boolean, work: suspend () -> Unit) = run(key, Priority(background), work)

    suspend fun run(key: Any, priority: Priority, work: suspend () -> Unit) {
        val ticket = Ticket(key, false)
        try {
            synchronized(this) {
                ticket.background = priority.background
                waiting.add(ticket)
                dispatch()
            }
            if (ticket.ready.await()) {
                currentCoroutineContext().ensureActive()
                work()
            }
        } finally {
            synchronized(this) {
                waiting.remove(ticket)
                if (ticket.admitted) {
                    active--
                    if (ticket.background) speculative--
                }
                dispatch()
            }
        }
    }
}
