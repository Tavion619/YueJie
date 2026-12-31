package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.ui.base.activity.MotionDemand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MotionDemandTest {
    private val events = mutableListOf<Boolean>()
    private val demand = MotionDemand { events.add(it) }

    @Test
    fun flingOutlivesTouch() {
        demand.set("touch", true)
        demand.set("fling", true)
        demand.set("touch", false)
        assertEquals(listOf(true), events)
        demand.set("fling", false)
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun duplicateEventsAreSilent() {
        repeat(100) { demand.set("tab", true) }
        repeat(100) { demand.set("tab", false) }
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun staleDisposalCannotCancelNewTransition() {
        val old = Any()
        demand.set(old, true)
        demand.reset()
        demand.reset()
        demand.set(Any(), true)
        demand.set(old, false)
        assertEquals(listOf(true, false, true), events)
    }
}
