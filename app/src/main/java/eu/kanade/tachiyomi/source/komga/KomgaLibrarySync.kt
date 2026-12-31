package eu.kanade.tachiyomi.source.komga

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import java.io.File
import kotlin.time.Clock

/**
 * Turns the signed-in Komga server library directly into the app's library shelf.
 *
 * Runs after sign-in and on every launch so the shelf always matches the server listing:
 * series added on the server are added to the shelf, series removed from the server are
 * removed from the shelf, and series that Komga cannot serve as readable pages (no ready books)
 * are kept off the shelf.
 */
@Inject
@SingleIn(AppScope::class)
class KomgaLibrarySync(
    private val store: KomgaServerStore,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateManga: UpdateManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val syncChaptersWithSource: SyncChaptersWithSource,
    private val mangaRepository: MangaRepository,
    private val coverCache: CoverCache,
) {

    private val mutex = Mutex()

    /**
     * @param force re-check series that were previously found unreadable (used by the manual
     * "sync shelf" action, e.g. after the user replaced an EPUB on the server with a readable book).
     */
    suspend fun sync(
        force: Boolean = false,
        onWarning: ((String) -> Unit)? = null,
        report: (String) -> Unit = {},
    ): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            var imported = 0
            val servers = store.getServers()
            servers.forEach { server ->
                val source = KomgaSource(server)
                val remoteSeries = mutableListOf<SManga>()
                val memberships = mutableMapOf<String, String>()
                var page = 1
                try {
                    while (true) {
                        report("读取书架 · 第 $page 页")
                        val result = source.shelfPage(page, memberships)
                        remoteSeries.addAll(result.mangas)
                        if (!result.hasNextPage) break
                        page++
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    (onWarning ?: report)("书架读取失败，请检查网络和账号权限")
                    // A failed listing must never wipe the shelf.
                    logcat(LogPriority.WARN, e) { "Failed to fetch Komga library for ${server.displayName}" }
                    return@forEach
                }

                // 完整分页后再替换归属；媒体库接口不可用时不影响原有书架同步。
                try {
                    store.saveMedia(server, source.mediaLibraries(), memberships)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    (onWarning ?: report)("媒体库读取失败，保留原有分类")
                    logcat(LogPriority.WARN) { "Komga media libraries unavailable" }
                    store.saveMedia(server, null, memberships)
                }

                // Phase 1: make the shelf match the server.
                // A successful empty listing means the server library is empty, so the shelf is cleared.
                val readable = if (force) {
                    remoteSeries
                } else {
                    remoteSeries.filterNot { store.isSeriesMarkedUnreadable(source.id, it.url) }
                }
                val keptUrls = readable.map { normalizeUrl(it.url) }.toSet()
                var locals: List<Manga> = emptyList()
                if (readable.isNotEmpty()) {
                    locals = networkToLocalManga(readable.map { it.toDomainManga(source.id) })
                    val now = Clock.System.now()
                    updateManga.awaitAll(locals.map { MangaUpdate(it.id) { favoriteAt = now } })
                    imported += locals.size
                }

                // Drop favorites that are no longer on the shelf: removed on the server,
                // or unreadable (no ready books) series.
                val stale = mangaRepository.getFavorites()
                    .filter { it.source == source.id && normalizeUrl(it.url) !in keptUrls }
                if (stale.isNotEmpty()) {
                    updateManga.awaitAll(stale.map { MangaUpdate(it.id) { favoriteAt = null } })
                }

                // Phase 2: fill in details and chapters for series that have none yet.
                locals.forEachIndexed { index, local ->
                    try {
                        report("同步作品 ${index + 1}/${locals.size}")
                        val existing = getChaptersByMangaId.await(local.id)
                        if (!force && existing.isNotEmpty()) return@forEachIndexed
                        val update = source.getMangaUpdate(
                            readable[index],
                            emptyList(),
                            fetchDetails = existing.isEmpty(),
                            fetchChapters = true,
                        )
                        // Do not let an empty or incomplete server listing remove existing manga downloads.
                        if (existing.isNotEmpty()) {
                            val urls = update.chapters.map { it.url }.toSet()
                            if (!existing.all { it.url in urls }) {
                                (onWarning ?: report)("章节列表不完整，同步失败，保留本地记录")
                            } else if (urls.size > existing.size || update.chapters.any { isKomgaEpub(it.url) }) {
                                syncChaptersWithSource.await(update.chapters, local, source)
                            }
                            return@forEachIndexed
                        }
                        if (update.chapters.isEmpty()) {
                            // No readable books (e.g. no ready books): keep it off the shelf and remember
                            // it so the next launch does not re-fetch its books again.
                            store.markSeriesUnreadable(source.id, local.url)
                            updateManga.awaitAll(listOf(MangaUpdate(local.id) { favoriteAt = null }))
                            imported = (imported - 1).coerceAtLeast(0)
                            return@forEachIndexed
                        }
                        store.clearSeriesUnreadable(source.id, local.url)
                        val refreshed = networkToLocalManga(update.manga.toDomainManga(source.id))
                        updateManga.awaitUpdateFavorite(refreshed.id, true)
                        syncChaptersWithSource.await(update.chapters, refreshed, source)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        (onWarning ?: report)("部分章节获取失败，请重试")
                        logcat(LogPriority.WARN, e) { "Failed to load chapters for ${local.title}" }
                    }
                }

                // Manual sync also reconciles covers: Komga keeps the same thumbnail URL when a
                // cover is replaced on the server, so cached covers never invalidate on their own.
                if (force && locals.isNotEmpty()) {
                    refreshChangedCovers(source, locals)
                }
            }

            // Drop Komga favorites whose server was removed from settings: no server loop owns
            // them anymore, so they would otherwise linger on the shelf as dead entries.
            val configuredSourceIds = servers.map { it.sourceId }.toSet()
            val orphaned = mangaRepository.getFavorites()
                .filter {
                    it.source !in configuredSourceIds && normalizeUrl(it.url).startsWith(KOMGA_SERIES_URL_PREFIX)
                }
            if (orphaned.isNotEmpty()) {
                updateManga.awaitAll(orphaned.map { MangaUpdate(it.id) { favoriteAt = null } })
            }
            imported
        }
    }

    private suspend fun refreshChangedCovers(source: KomgaSource, locals: List<Manga>) {
        locals.forEach { local ->
            val current = mangaRepository.getMangaById(local.id) ?: return@forEach
            if (!current.favorite) return@forEach
            refreshCoverIfChanged(source, current)
        }
    }

    /**
     * Compares the series thumbnail served by Komga with the cached cover file. A replaced
     * cover keeps the same thumbnail URL, so nothing else would invalidate Coil's memory key
     * or the on-disk cover. Changed covers are written straight into the cover cache and
     * `coverLastModified` is bumped so the shelf reloads them.
     *
     * @return true when a new cover was stored and the shelf entry was updated.
     */
    suspend fun refreshCoverIfChanged(source: KomgaSource, manga: Manga): Boolean {
        val coverUrl = manga.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return false
        return try {
            val bytes = source.fetchThumbnailBytes(coverUrl)
            val coverFile = coverCache.getCoverFile(coverUrl) ?: return false
            if (coverFile.exists() && coverFile.readBytes().contentEquals(bytes)) return false
            writeCoverFile(coverFile, bytes)
            updateManga.awaitUpdateCoverLastModified(manga.id)
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.WARN, e) { "Failed to refresh cover for ${manga.title}" }
            false
        }
    }

    private fun writeCoverFile(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        // Write beside the target and rename so a concurrent Coil read never sees a partial file.
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(file)) {
            temp.delete()
            file.writeBytes(bytes)
        }
    }

    private fun normalizeUrl(url: String): String = url.trimEnd('/')

    private companion object {
        const val KOMGA_SERIES_URL_PREFIX = "/api/v1/series/"
    }
}
