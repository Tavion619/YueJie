package eu.kanade.tachiyomi.ui.reader

import eu.kanade.presentation.library.components.shelfCellWidth
import eu.kanade.tachiyomi.data.coil.boundedSample
import eu.kanade.tachiyomi.ui.library.ShelfChoice
import eu.kanade.tachiyomi.ui.reader.epub.ReadingPace
import eu.kanade.tachiyomi.ui.reader.epub.weightedProgress
import eu.kanade.tachiyomi.ui.reader.loader.PageScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QualityTest {
    @Test
    fun duplicateReaderLaunchWaitsForReturn() {
        val gate = ReaderLaunchGate()
        var count = 0
        gate.launch { count++ }
        gate.resume()
        repeat(10) { gate.launch { count++ } }
        assertEquals(1, count)
        gate.pause()
        gate.resume()
        gate.launch { count++ }
        assertEquals(2, count)
    }

    @Test
    fun staleLookupCannotUnlockCurrentReaderLaunch() {
        val gate = ReaderLaunchGate()
        gate.resume()
        val old = checkNotNull(gate.begin())
        gate.pause()
        gate.resume()
        val current = checkNotNull(gate.begin())
        gate.cancel(old)
        assertTrue(!gate.owns(old) && gate.owns(current))
        gate.cancel(current)
        assertTrue(gate.begin() != null)
    }

    @Test
    fun threeColumnsDoNotAssignExtraPixelsToCovers() {
        assertEquals(402, shelfCellWidth(1232, 12, 3))
        assertEquals(98, shelfCellWidth(304, 4, 3))
        assertEquals(0, shelfCellWidth(4, 8, 3))
    }

    @Test
    fun compactFilterCountSurvivesRestore() {
        assertEquals(0, ShelfChoice.from(0).activeCount)
        assertEquals(1, ShelfChoice.from(3).activeCount)
        assertEquals(2, ShelfChoice.from(31).activeCount)
        assertEquals(1, ShelfChoice.from(31).toggle(1).activeCount)
    }

    @Test
    fun combinedFiltersAndMigration() {
        for (i in 0..4) assertEquals(i, ShelfChoice.from(i).code)
        for (sort in 1..2) {
            for (filter in 3..4) {
                val choice = ShelfChoice.from(sort).toggle(filter)
                assertEquals(choice, ShelfChoice.from(choice.code))
                assertEquals(sort, choice.toggle(filter).code)
                assertEquals(filter, choice.toggle(sort).code)
                assertEquals(0, choice.toggle(0).code)
            }
        }
        assertEquals(0, ShelfChoice.from(999).code)
    }

    @Test
    fun partialChapterAndUnequalVolumes() {
        assertEquals(0.495, weightedProgress(listOf(0.99, 0.0), listOf(100, 100)), 1e-6)
        assertEquals(0.25, weightedProgress(listOf(1.0, 0.0), listOf(100, 300)))
        assertEquals(0.5, weightedProgress(listOf(1.0, 0.0), listOf(100, 0)))
        assertEquals(0.0, weightedProgress(listOf(Double.NaN), listOf(0)))
    }

    @Test
    fun sampleBeforeAllocating() {
        assertEquals(2, boundedSample(640, 24576, 2, 256L shl 20))
        assertEquals(4, boundedSample(4096, 49152, 1, 256L shl 20))
        assertEquals(1, boundedSample(1280, 2048, 1, 256L shl 20))
    }

    @Test
    fun paceFallsBackThenLearns() {
        val pace = ReadingPace()
        pace.previous = 1
        assertTrue(pace.estimate(3, "屏").contains("30 秒"))
        pace.previous = 20000L
        assertTrue(pace.estimate(3, "屏").contains("历史"))
        for (i in 0..3) pace.observe("a", i.toDouble(), i * 12000L)
        assertEquals(12000L, pace.median)
        assertTrue(pace.estimate(3, "屏").contains("本次"))
    }

    @Test
    fun promotionBeforeEnqueue() = runBlocking {
        withTimeout(3000) {
            val scheduler = PageScheduler()
            val gate = CompletableDeferred<Unit>()
            repeat(3) {
                launch(start = CoroutineStart.UNDISPATCHED) { scheduler.run(Any(), true) { gate.await() } }
            }
            val key = Any()
            val priority = PageScheduler.Priority(true)
            scheduler.promote(key, priority)
            scheduler.run(key, priority) { gate.complete(Unit) }
        }
    }

    @Test
    fun prioritiesAndRetirement() = runBlocking {
        withTimeout(3000) {
            val scheduler = PageScheduler()
            val keys = List(10) { Any() }
            val started = mutableListOf<Int>()
            val gate = CompletableDeferred<Unit>()
            fun request(i: Int, background: Boolean) = launch(start = CoroutineStart.UNDISPATCHED) {
                scheduler.run(keys[i], background) {
                    started.add(i)
                    gate.await()
                }
            }
            val jobs = (0..5).map { request(it, true) }
            assertEquals(listOf(0, 1, 2), started)
            scheduler.promote(keys[5])
            yield()
            request(6, false)
            request(7, false)
            assertEquals(listOf(0, 1, 2, 5, 6), started)
            scheduler.retire { it === keys[3] }
            jobs[1].cancelAndJoin()
            yield()
            assertEquals(7, started.last())
            gate.complete(Unit)
            jobs.forEach { it.join() }
            assertEquals(setOf(0, 1, 2, 4, 5, 6, 7), started.toSet())
        }
    }
}
