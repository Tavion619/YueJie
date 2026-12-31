package eu.kanade.tachiyomi.ui.reader.loader

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PreloadWindowTest {
    @Test
    fun cancelledPreviewDoesNotQueueStaleDownloads() = runBlocking {
        withTimeout(3000) {
            val gate = PreviewGate()
            val download = Job()
            val started = mutableListOf<Int>()
            fun request(index: Int) = launch(start = CoroutineStart.UNDISPATCHED) {
                gate.await {
                    started.add(index)
                    if (index == 0) download else null
                }
            }
            request(0).cancelAndJoin()
            repeat(50) { request(it + 1).cancelAndJoin() }
            val last = request(51)
            assertTrue(download.isActive)
            assertEquals(listOf(0), started)
            download.complete()
            last.join()
            assertEquals(listOf(0, 51), started)
        }
    }

    @Test
    fun previewSlotSurvivesFailureAndCacheHit() = runBlocking {
        withTimeout(3000) {
            val gate = PreviewGate()
            assertTrue(runCatching { gate.await { error("failed") } }.isFailure)
            gate.await { null }
            gate.await { Job().apply { complete() } }
            gate.await { null }
        }
    }

    @Test
    fun meteredNeverExpands() {
        assertEquals(50..50, preloadWindow(50, 150, false, true))
        assertEquals(50..50, preloadWindow(50, 150, false, false))
    }

    @Test
    fun fastWindowIsBounded() {
        assertEquals(47..62, preloadWindow(50, 10000, true, true))
        assertEquals(47..57, preloadWindow(50, 10000, true, false))
    }

    @Test
    fun firstAndLastStayInsideChapter() {
        for (size in 1..128) {
            for (index in 0 until size) {
                val range = preloadWindow(index, size, true, true)
                assertTrue(index in range && range.first >= 0 && range.last < size && range.count() <= 16)
            }
        }
    }
}
