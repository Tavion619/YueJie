package eu.kanade.tachiyomi.source.komga

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.track.komga.ReadProgressUpdateV2Dto
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import logcat.LogPriority
import okhttp3.CacheControl
import okhttp3.CookieJar
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.model.Manga
import uy.kohesive.injekt.injectLazy

/**
 * Mirrors local reading progress back to the signed-in Komga server automatically.
 * Local progress always wins: remote progress is never pulled over the device.
 */
@Inject
@SingleIn(AppScope::class)
class KomgaProgressSync(
    private val store: KomgaServerStore,
    private val network: NetworkHelper,
    private val getLibraryManga: GetLibraryManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {
    private val json: Json by injectLazy()

    private val mutex = Mutex()
    private val lastSent = HashMap<String, Double>()

    private val client by lazy {
        network.client.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .build()
    }

    private fun baseHeaders(server: KomgaServer): Headers = Headers.Builder()
        .add("User-Agent", "Yuejie v${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
        .add("Accept", "application/json")
        .add("Cache-Control", "no-cache")
        .apply {
            server.authorizationHeader?.let { add("Authorization", it) }
        }
        .build()

    suspend fun sync(manga: Manga, chapter: Chapter) {
        if (isKomgaEpub(chapter.url)) return
        val server = serverFor(manga.source) ?: return
        val number = chapter.chapterNumber.toDouble()
        if (number <= 0.0) return
        push(server, manga.url, number)
    }

    /**
     * Called right after sign-in: pushes the locally recorded progress of all
     * Komga titles in the library to the server, without overwriting local state.
     */
    suspend fun syncLibraryProgress() {
        val servers = store.getServers()
        if (servers.isEmpty()) return
        val library: List<LibraryManga> = getLibraryManga.await()
        library.forEach { item ->
            val server = serverFor(item.manga.source) ?: return@forEach
            val lastRead = getChaptersByMangaId.await(item.manga.id)
                .filter { it.read && !isKomgaEpub(it.url) }
                .maxOfOrNull { it.chapterNumber.toDouble() }
                ?: return@forEach
            if (lastRead > 0.0) {
                push(server, item.manga.url, lastRead)
            }
        }
    }

    private fun serverFor(sourceId: Long): KomgaServer? =
        store.getServers().firstOrNull { it.sourceId == sourceId }

    private suspend fun push(server: KomgaServer, mangaUrl: String, number: Double) {
        if (!mangaUrl.startsWith("/api/v1/series/")) return
        val seriesId = mangaUrl.substringAfter("/api/v1/series/").substringBefore('/')
        if (seriesId.isBlank()) return
        val key = "${server.sourceId}:$seriesId"

        mutex.withLock {
            if (lastSent[key] == number) return@withLock
            val url = "${server.normalizedUrl}/api/v2/series/$seriesId/read-progress/tachiyomi"
            val payload = json.encodeToString(ReadProgressUpdateV2Dto(number))
            val request = Request.Builder()
                .url(url)
                .headers(baseHeaders(server))
                .cacheControl(CacheControl.Builder().noCache().noStore().build())
                .put(payload.toRequestBody("application/json".toMediaType()))
                .build()
            try {
                withContext(Dispatchers.IO) {
                    client.newCall(request).awaitSuccess().close()
                }
                lastSent[key] = number
            } catch (e: Exception) {
                lastSent.remove(key)
                logcat(LogPriority.WARN, e) { "Failed to sync Komga read progress for $seriesId" }
            }
        }
    }
}
