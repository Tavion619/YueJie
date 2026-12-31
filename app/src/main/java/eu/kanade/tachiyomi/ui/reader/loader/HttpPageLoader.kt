package eu.kanade.tachiyomi.ui.reader.loader

import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Loader used to load chapters from an online source.
 */
internal class HttpPageLoader(
    private val chapter: ReaderChapter,
    private val source: HttpSource,
    private val chapterCache: ChapterCache,
    private val appScope: CoroutineScope,
    private val canLoadAhead: () -> Boolean,
) : PageLoader() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private companion object {
        val scheduler = PageScheduler()
    }

    private val preview = PreviewGate()

    suspend fun preparePreview(page: ReaderPage) = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: return@withContext
        fun cached(): Boolean {
            if (!chapterCache.isImageInCache(url)) return false
            page.stream = { chapterCache.getImageFile(url).inputStream() }
            return true
        }
        if (cached() || !canLoadAhead()) return@withContext
        preview.await {
            if (cached() || !canLoadAhead()) return@await null
            if (page.status == Page.State.Ready) page.status = Page.State.Queue
            launchLoadOnce(page, background = true)
        }
    }

    private val chunkProcessLock = Any()
    private var chunkProcessJob: Job? = null
    private class Request(val job: Job, val priority: PageScheduler.Priority)
    private val downloadJobs = ConcurrentHashMap<Int, Request>()

    private val lastRequest = java.util.concurrent.atomic.AtomicLong()
    private val lastIndexRequested = java.util.concurrent.atomic.AtomicInteger(-1)
    override var isLocal: Boolean = false

    /**
     * Returns the page list for a chapter. It tries to return the page list from the local cache,
     * otherwise fallbacks to network.
     */
    override suspend fun getPages(): List<ReaderPage> {
        val pages = try {
            chapterCache.getPageListFromCache(chapter.chapter)
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            source.getPageList(chapter.chapter.toSChapter())
        }
        return pages.mapIndexed { index, page ->
            // Don't trust sources and use our own indexing
            ReaderPage(index, page.url, page.imageUrl).also {
                // Loading starts below, before ChapterLoader gets to set this, and chapter is a lateinit
                it.chapter = chapter
            }
        }
            .also {
                if (it.isNotEmpty()) it.loadByRollingChunked(chapter.chapter.lastPageRead.coerceIn(it.indices), 1, 1)
            }
    }

    /**
     * Loads a page through the queue. Handles re-enqueueing pages if they were evicted from the cache.
     */
    override suspend fun loadPage(page: ReaderPage) = withContext(Dispatchers.IO) {
        val imageUrl = page.imageUrl

        // Check if the image has been deleted
        if (page.status == Page.State.Ready && imageUrl != null && !chapterCache.isImageInCache(imageUrl)) {
            page.status = Page.State.Queue
        }

        // Automatically retry failed pages when subscribed to this page
        if (page.status is Page.State.Error) {
            page.status = Page.State.Queue
        }

        // Start the page being read before anything else. Planning the chunks walks the whole chapter and takes
        // chunkProcessLock, and the chain only reaches this page once it has, so don't make it wait on either.
        val request = launchLoadOnce(page)
        // A stale queued prefetch can be retired just before its page becomes visible.
        request?.invokeOnCompletion {
            if (!isRecycled && page.status == Page.State.Queue) {
                downloadJobs[page.index]?.takeIf { it.job === request }?.let { downloadJobs.remove(page.index, it) }
                launchLoadOnce(page)
            }
        }

        val pages = page.chapter.pages.orEmpty()
        if (page.index !in pages.indices) return@withContext
        // Do not cancel a sibling holder's visible request. Only retire the old prefetch chain.
        pages.loadByRollingChunked(page.index, 3, 5)
    }

    /**
     * Retries a page. This method is only called from user interaction on the viewer.
     */
    override fun retryPage(page: ReaderPage) {
        if (page.status is Page.State.Error) {
            page.status = Page.State.Queue
        }

        val pageIndex = page.index
        val job = scope.launch(start = CoroutineStart.LAZY) {
            scheduler.run(page, false) { internalLoadPage(page, force = true) }
        }
        val request = Request(job, PageScheduler.Priority(false))
        val previous = downloadJobs.put(pageIndex, request)
        job.invokeOnCompletion { downloadJobs.remove(pageIndex, request) }
        previous?.job?.cancel()
        job.start()
    }

    override fun recycle() {
        super.recycle()
        scope.cancel()
        downloadJobs.clear()

        // Cache current page list progress for online chapters to allow a faster reopen
        chapter.pages?.let { pages ->
            appScope.launch(Dispatchers.IO) {
                try {
                    // Convert to pages without reader information
                    val pagesToSave = pages.map { Page(it.index, it.url, it.imageUrl) }
                    chapterCache.putPageListToCache(chapter.chapter, pagesToSave)
                } catch (e: Throwable) {
                    if (e is CancellationException) {
                        throw e
                    }
                }
            }
        }
    }

    /**
     * Starts loading [page] unless it's already loaded or a load is already in flight for it. Claiming the slot and
     * starting the job has to be atomic, otherwise two chunk chains can both launch the same page.
     */
    private fun launchLoadOnce(page: ReaderPage, background: Boolean = false): Job? {
        val pageIndex = page.index

        // A page another chain is already loading still counts towards this chunk, otherwise the chain moves on
        // and starts the next chunk while it's in flight
        fun reuse(request: Request): Job {
            if (!background) scheduler.promote(page, request.priority)
            return request.job
        }
        downloadJobs[pageIndex]?.let { return reuse(it) }
        if (page.status !is Page.State.Queue && page.status !is Page.State.Error) return null

        val priority = PageScheduler.Priority(background)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            scheduler.run(page, priority) { internalLoadPage(page) }
        }
        val request = Request(job, priority)
        val running = downloadJobs.putIfAbsent(pageIndex, request)
        if (running != null) {
            job.cancel()
            return reuse(running)
        }
        job.invokeOnCompletion { downloadJobs.remove(pageIndex, request) }
        job.start()
        return job
    }

    private fun List<ReaderPage>.loadByRollingChunked(
        index: Int,
        chunkStartSize: Int,
        chunkEndSize: Int,
    ) {
        val items = this
        // When loading ahead isn't allowed, only the pages around the one being read load
        val now = android.os.SystemClock.uptimeMillis()
        val previous = lastRequest.getAndSet(now)
        val delta = index - lastIndexRequested.getAndSet(index)
        val backward = delta == -1
        val range = preloadWindow(index, size, canLoadAhead(), now - previous in 1..400, backward)
        val chunks = buildList {
            add(items[index])
            if (backward) {
                if (index < range.last) add(items[index + 1])
                for (i in index - 1 downTo range.first) add(items[i])
                for (i in index + 2..range.last) add(items[i])
            } else {
                if (index > range.first) add(items[index - 1])
                for (i in index + 1..range.last) add(items[i])
                for (i in index - 2 downTo range.first) add(items[i])
            }
        }.rollingChunked(chunkStartSize, chunkEndSize)

        // Every visible page holder calls loadPage, so this runs concurrently
        synchronized(chunkProcessLock) {
            scheduler.retire { it is ReaderPage && it.chapter === chapter && it.index !in range }
            chunkProcessJob?.cancel()
            chunkProcessJob = scope.launch {
                for (chunk in chunks) {
                    val jobs = chunk.mapNotNull { page -> launchLoadOnce(page, background = page.index != index) }
                    jobs.joinAll()
                }
            }
        }
    }

    /**
     * Splits the list into chunks with rolling sizes between a starting size and an ending size.
     *
     * The chunking process starts with the given `startSize` and increases by 1 until it reaches
     * the `endSize`, at which point it continues with the `endSize` size for the remaining items.
     */
    private fun <T> List<T>.rollingChunked(startSize: Int, endSize: Int): List<List<T>> {
        // A start size of 0 never advances the index
        require(startSize >= 1) { "startSize must be at least 1, was $startSize" }
        val thisSize = this.size
        val result = ArrayList<List<T>>()
        var chunkSize = startSize
        var index = 0
        while (index < thisSize) {
            val localChunkSize = chunkSize.coerceAtMost(thisSize - index)
            result.add(List(localChunkSize) { this[it + index] })
            index += chunkSize
            if (chunkSize < endSize) chunkSize += 1
        }
        return result
    }

    /**
     * Loads the page, retrieving the image URL and downloading the image if necessary.
     * Downloaded images are stored in the chapter cache.
     *
     * @param page the page whose source image has to be downloaded.
     */
    private suspend fun internalLoadPage(page: ReaderPage, force: Boolean = false) {
        try {
            if (page.imageUrl.isNullOrEmpty()) {
                page.status = Page.State.LoadPage
                page.imageUrl = source.getImageUrl(page)
            }
            val imageUrl = page.imageUrl!!

            if (force || !chapterCache.isImageInCache(imageUrl)) {
                page.status = Page.State.DownloadImage
                val imageResponse = try {
                    source.getImage(page)
                } catch (e: java.io.IOException) {
                    if (e !is java.net.SocketTimeoutException && e !is java.net.SocketException) throw e
                    kotlinx.coroutines.delay(650L)
                    source.getImage(page)
                }
                chapterCache.putImageToCache(imageUrl, imageResponse)
            }

            page.stream = { chapterCache.getImageFile(imageUrl).inputStream() }
            page.status = Page.State.Ready
        } catch (e: Throwable) {
            if (e is CancellationException) {
                // Chunk chains get cancelled on every page turn, so a cancelled page isn't an error. Put it back in
                // the queue, otherwise it's stuck in a state no later pass will pick up.
                page.status = Page.State.Queue
                throw e
            }
            page.status = Page.State.Error(e)
        }
    }
}

// A cancelled preview leaves its shared download alive. Keep its slot until the download itself ends.
internal class PreviewGate {
    private val slot = kotlinx.coroutines.sync.Semaphore(1)

    suspend fun await(start: () -> Job?) {
        slot.acquire()
        val job = try {
            start()
        } catch (e: Throwable) {
            slot.release()
            throw e
        }
        if (job == null) {
            slot.release()
            return
        }
        job.invokeOnCompletion { slot.release() }
        job.join()
    }
}

internal fun preloadWindow(
    index: Int,
    size: Int,
    unrestricted: Boolean,
    fast: Boolean,
    backward: Boolean = false,
): IntRange {
    require(index in 0 until size)
    val ahead = when {
        !unrestricted -> 0
        fast -> 12
        else -> 7
    }
    val back = if (unrestricted) 3 else 0
    val left = if (backward) ahead else back
    val right = if (backward) back else ahead
    return (index - left).coerceAtLeast(0)..(index + right).coerceAtMost(size - 1)
}
