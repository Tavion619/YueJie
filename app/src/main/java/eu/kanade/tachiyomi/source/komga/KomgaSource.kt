package eu.kanade.tachiyomi.source.komga

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.CookieJar
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.time.Instant

/**
 * Built-in Komga client. One instance is created per configured [KomgaServer].
 */
class KomgaSource(
    private val server: KomgaServer,
) : HttpSource() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override val id: Long = server.sourceId

    override val name: String = server.displayName

    /**
     * Komga libraries can contain any language, so use the multi-language bucket
     * (enabled by default in the source language filter).
     */
    override val lang: String = "all"

    override val baseUrl: String = server.normalizedUrl

    override val supportsLatest: Boolean = true

    override fun headersBuilder(): Headers.Builder = super.headersBuilder().apply {
        server.authorizationHeader?.let { add("Authorization", it) }
    }

    /**
     * Only Basic auth is used for Komga; never send the WebView's Komga session cookies
     * so an old session cannot mask changed or revoked credentials.
     */
    override val client: OkHttpClient by lazy {
        network.client.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .build()
    }

    /**
     * Komga returns the raw book file (e.g. PDF) unless the request prefers an image.
     */
    private val imageHeaders: Headers by lazy {
        headers.newBuilder()
            .set("Accept", "image/*,*/*;q=0.8")
            .build()
    }

    // Browse

    override suspend fun getPopularManga(page: Int): MangasPage = fetchSeries(page, query = null, sort = "name,asc")

    override suspend fun getLatestUpdates(page: Int): MangasPage =
        fetchSeries(page, query = null, sort = "lastModifiedDate,desc")

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        fetchSeries(page, query = query.trim().ifEmpty { null }, sort = "name,asc")

    override fun getFilterList(): FilterList = FilterList()

    internal suspend fun mediaLibraries() = apiGet(
        apiUrl("api", "v1", "libraries"),
        ListSerializer(KomgaMediaLibrary.serializer()),
    )

    internal suspend fun shelfPage(page: Int, memberships: MutableMap<String, String>) =
        fetchSeries(page, null, "name,asc", memberships)

    private suspend fun fetchSeries(
        page: Int,
        query: String?,
        sort: String,
        memberships: MutableMap<String, String>? = null,
    ): MangasPage {
        val url = apiUrl("api", "v1", "series") {
            addQueryParameter("page", (page - 1).coerceAtLeast(0).toString())
            addQueryParameter("size", PAGE_SIZE.toString())
            addQueryParameter("sort", sort)
            addQueryParameter("deleted", "false")
            if (!query.isNullOrBlank()) addQueryParameter("search", query)
        }
        val result = apiGet(url, KomgaSeriesPageDto.serializer())
        if (memberships != null) result.content.forEach { memberships["/api/v1/series/${it.id}"] = it.libraryId }
        val hasNextPage = if (result.totalPages > 0) {
            page < result.totalPages
        } else {
            result.content.size >= PAGE_SIZE
        }
        return MangasPage(result.content.map { it.toSManga() }, hasNextPage)
    }

    // Details and chapters

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = supervisorScope {
        val seriesId = seriesIdOf(manga)
        val details = if (fetchDetails) async { fetchSeriesDetails(seriesId, manga) } else null
        val chapterList = if (fetchChapters) async { fetchChapters(seriesId) } else null
        SMangaUpdate(details?.await() ?: manga, chapterList?.await() ?: chapters)
    }

    private suspend fun fetchSeriesDetails(seriesId: String, existing: SManga): SManga {
        val dto = apiGet(apiUrl("api", "v1", "series", seriesId), KomgaSeriesDto.serializer())
        return dto.toSManga(existing)
    }

    private suspend fun fetchChapters(seriesId: String): List<SChapter> {
        val url = apiUrl("api", "v1", "series", seriesId, "books") {
            addQueryParameter("unpaged", "true")
            addQueryParameter("media_status", "READY")
            addQueryParameter("deleted", "false")
        }
        val books = apiGet(url, KomgaBookListDto.serializer()).content
        return books
            .sortedWith(
                compareBy<KomgaBookDto>(
                    { it.metadata.numberSort ?: it.number.toDouble() },
                    { it.name },
                ),
            )
            .map { it.toSChapter() }
    }

    // Pages

    internal suspend fun downloadEpub(path: String, output: java.io.OutputStream) {
        require(isKomgaEpub(path))
        val url = "$baseUrl${path.substringBefore('#')}/file"
        client.newCall(GET(url, headers)).awaitSuccess().use { response ->
            val input = response.body.byteStream().buffered()
            input.mark(4)
            check(input.read() == 80 && input.read() == 75 && input.read() == 3 && input.read() == 4) { "无效的 EPUB 文件" }
            input.reset()
            val count = input.copyTo(output)
            val length = response.body.contentLength()
            check(length < 0 || count == length) { "EPUB 文件下载不完整" }
        }
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val bookId = chapter.url.substringAfterLast('/')
        val pages = apiGet(
            apiUrl("api", "v1", "books", bookId, "pages"),
            ListSerializer(KomgaBookPageDto.serializer()),
        )
        return pages
            .sortedBy { it.number }
            .mapIndexed { index, dto ->
                val pageUrl = apiUrl("api", "v1", "books", bookId, "pages", dto.number.toString()).toString()
                Page(index = index, url = pageUrl, imageUrl = pageUrl)
            }
    }

    override suspend fun getImageUrl(page: Page): String = page.imageUrl ?: page.url

    override fun imageRequest(page: Page): Request = GET(page.imageUrl ?: page.url, imageHeaders)

    /**
     * Downloads the raw cover bytes for a series thumbnail URL. Komga keeps the same
     * thumbnail URL when a cover is replaced, so manual shelf sync compares these bytes
     * with the cached cover to detect server-side changes.
     */
    suspend fun fetchThumbnailBytes(url: String): ByteArray {
        return client.newCall(GET(url, headers)).awaitSuccess().use { response ->
            response.body.bytes()
        }
    }

    // Helpers

    private fun apiUrl(vararg segments: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl {
        return baseUrl.toHttpUrl().newBuilder().apply {
            segments.forEach { addPathSegment(it) }
            query()
        }.build()
    }

    private suspend fun <T> apiGet(url: HttpUrl, deserializer: DeserializationStrategy<T>): T {
        return client.newCall(GET(url.toString(), headers)).awaitSuccess().use { response ->
            json.decodeFromString(deserializer, response.body.string())
        }
    }

    private fun seriesIdOf(manga: SManga): String = manga.url.substringAfterLast('/')

    private fun KomgaSeriesDto.toSManga(existing: SManga? = null): SManga {
        val target = existing?.copy() ?: SManga.create()
        target.url = "/api/v1/series/$id"
        target.title = metadata.title?.takeIf { it.isNotBlank() }
            ?: name.ifBlank { id }
        target.thumbnail_url = "$baseUrl/api/v1/series/$id/thumbnail"
        target.author = booksMetadata.authors
            .map { it.name.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.joinToString()
        target.genre = (metadata.genres + metadata.tags)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .takeIf { it.isNotEmpty() }
            ?.joinToString()
        target.description = metadata.summary?.takeIf { it.isNotBlank() }
        target.status = when (metadata.status?.uppercase()) {
            "ONGOING" -> SManga.ONGOING
            "ENDED" -> SManga.COMPLETED
            "HIATUS" -> SManga.ON_HIATUS
            "ABANDONED" -> SManga.CANCELLED
            else -> SManga.UNKNOWN
        }
        if (existing != null) {
            target.initialized = true
        }
        return target
    }

    private fun KomgaBookDto.toSChapter(): SChapter = SChapter.create().apply {
        url = readerPath()
        name = metadata.title?.takeIf { it.isNotBlank() }
            ?: name.ifBlank { number.toString() }
        chapter_number = (metadata.numberSort ?: number.toDouble()).toFloat()
        date_upload = parseTimestamp(lastModified ?: created)
        scanlator = null
    }

    private fun parseTimestamp(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(value).toEpochMilliseconds() }.getOrDefault(0L)
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
