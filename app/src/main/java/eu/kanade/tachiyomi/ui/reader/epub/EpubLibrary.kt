@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package eu.kanade.tachiyomi.ui.reader.epub

import android.app.Application
import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.komga.KomgaServer
import eu.kanade.tachiyomi.source.komga.KomgaSource
import eu.kanade.tachiyomi.source.komga.isKomgaEpub
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.metro.AppCoroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.PositionsService
import org.readium.r2.shared.publication.services.positionsServiceFactory
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.FileExtension
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.asset.ResourceAsset
import org.readium.r2.shared.util.format.Format
import org.readium.r2.shared.util.format.FormatSpecification
import org.readium.r2.shared.util.format.Specification
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.shared.util.http.HttpError
import org.readium.r2.shared.util.http.HttpRequest
import org.readium.r2.shared.util.http.HttpResponse
import org.readium.r2.shared.util.http.HttpStatus
import org.readium.r2.shared.util.http.HttpStreamResponse
import org.readium.r2.shared.util.http.HttpTry
import org.readium.r2.shared.util.http.fetchString
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.Resource
import org.readium.r2.shared.util.resource.StringResource
import org.readium.r2.shared.util.resource.filename
import org.readium.r2.shared.util.resource.mediaType
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import java.io.IOException
import kotlin.time.Clock
import eu.kanade.tachiyomi.R as AppR

@Inject
@SingleIn(AppScope::class)
class EpubLibrary(
    private val context: Context,
    private val mangaById: GetManga,
    private val chapterById: GetChapter,
    private val chaptersByManga: ChapterRepository,
    private val downloads: DownloadProvider,
    private val incognito: GetIncognitoState,
    private val history: UpsertHistory,
    private val update: UpdateChapter,
    @AppCoroutineScope private val scope: CoroutineScope,
) {
    private val syncLock = Mutex()
    private val shelfSlots = Semaphore(2)
    private val tocCounts by lazy { context.getSharedPreferences("epub-toc-counts", 0) }

    private fun tocKey(server: KomgaServer, url: String): String = java.util.UUID.nameUUIDFromBytes(
        "${server.id}\n${server.normalizedUrl}\n${server.username}\n$url".toByteArray(),
    ).toString()

    private val batch =
        mutableMapOf<Long, kotlinx.coroutines.CompletableDeferred<List<tachiyomi.domain.chapter.model.Chapter>>>()
    private suspend fun shelfVolumes(id: Long): List<tachiyomi.domain.chapter.model.Chapter> {
        val result = synchronized(batch) {
            if (batch.isEmpty()) {
                scope.launch(Dispatchers.IO) {
                    kotlinx.coroutines.delay(12)
                    val work = synchronized(batch) { batch.toMap().also { batch.clear() } }
                    try {
                        work.keys.chunked(100).forEach { ids ->
                            val rows = optional { chaptersByManga.getChaptersByMangaIds(ids) }.orEmpty()
                            ids.forEach { work.getValue(it).complete(rows[it].orEmpty()) }
                        }
                    } finally {
                        work.values.forEach { it.complete(emptyList()) }
                    }
                }
            }
            batch.getOrPut(id) { kotlinx.coroutines.CompletableDeferred() }
        }
        return result.await()
    }

    // null keeps the comic label; never report a partial volume total as the whole book.
    internal suspend fun shelfLabel(
        mangaId: Long,
        sourceId: Long,
        progress: (Float) -> Unit,
        loading: () -> Unit,
    ): String? = withContext(Dispatchers.IO) {
        val volumes = shelfVolumes(mangaId)
        if (volumes.isEmpty()) return@withContext null
        if (volumes.any { !isKomgaEpub(it.url) }) {
            if (volumes.none { isKomgaEpub(it.url) } && !incognito.await(sourceId)) {
                val sizes = context.getSharedPreferences("comic-sizes", 0)
                val weights = volumes.map { sizes.getInt(it.id.toString(), 0) }
                val parts = volumes.mapIndexed { i, item ->
                    when {
                        item.read -> 1.0
                        item.lastPageRead > 0 && weights[i] > 0 ->
                            ((item.lastPageRead + 1.0) / weights[i]).coerceIn(0.0, 0.999)
                        else -> 0.0
                    }
                }
                val fraction = weightedProgress(parts, weights)
                withContext(Dispatchers.Main.immediate) { progress(fraction.toFloat()) }
            }
            return@withContext null
        }
        val server = context.appGraph.komgaServerStore.getServers().firstOrNull { it.sourceId == sourceId }
            ?: return@withContext context.getString(AppR.string.yj_book)
        if (!incognito.await(sourceId)) {
            val weights = mutableListOf<Int>()
            val fractions = volumes.map { volume ->
                val endpoint = server.normalizedUrl + volume.url.substringBefore('#')
                val record = BookProgress(context, server, endpoint, null, false, syncLock, scope)
                weights.add(record.weight())
                val location = record.local()
                location?.locations?.totalProgression?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0)
                    ?: if (volume.read) 1.0 else null
            }
            // Never mix page counts with a single unit for unknown volumes.
            if (fractions.any { it != null }) {
                val fraction = weightedProgress(fractions.map { it ?: 0.0 }, weights)
                withContext(Dispatchers.Main.immediate) { progress(fraction.toFloat()) }
            }
        }
        var total = 0L
        for (volume in volumes) {
            val key = tocKey(server, volume.url)
            val cached = tocCounts.getInt(key, 0)
            if (cached <= 0) withContext(Dispatchers.Main.immediate) { loading() }
            fun fresh() = System.currentTimeMillis() - tocCounts.getLong("$key.checked", 0) in 0L until 86400000L
            val count = if (cached > 0 && fresh()) {
                cached
            } else {
                shelfSlots.withPermit {
                    val existing = tocCounts.getInt(key, 0)
                    if (existing > 0 && fresh()) {
                        existing
                    } else {
                        optional {
                            val book = open(mangaId, volume.id) {}
                            try {
                                book.publication.contentsLinks().size
                            } finally {
                                book.publication.close()
                            }
                        }
                    }
                }
            }
            val valid =
                count?.takeIf { it > 0 } ?: cached.takeIf { it > 0 }
                    ?: return@withContext context.getString(AppR.string.yj_book)
            total += valid
        }
        context.getString(AppR.string.yj_chapters, total)
    }
    private val epubCache by lazy { okhttp3.Cache(context.cacheDir.resolve("epub-http-v1"), 96L * 1024 * 1024) }

    internal suspend fun open(mangaId: Long, id: Long, trace: (String) -> Unit): Book = withContext(Dispatchers.IO) {
        val manga = checkNotNull(mangaById.await(mangaId))
        val chapter = checkNotNull(chapterById.await(id))
        check(chapter.mangaId == mangaId && isKomgaEpub(chapter.url))
        val graph = context.appGraph
        check(graph.komgaServerStore.isLoggedIn())
        val server = graph.komgaServerStore.getServers().first { it.sourceId == manga.source }
        val source = KomgaSource(server)
        val privateMode = incognito.await(manga.source)
        val endpoint = server.normalizedUrl + chapter.url.substringBefore('#')
        val offline = graph.basePreferences.downloadedOnly.get()
        trace("metadata")
        val dir = downloads.findChapterDir(chapter.name, chapter.scanlator, chapter.url, manga.title, source)
        val local = dir?.findFile("book.epub")?.uri
        val transport = BookTransport(
            server,
            source,
            endpoint,
            offline,
            if (privateMode ||
                offline
            ) {
                null
            } else {
                epubCache
            },
        )
        val app = context.applicationContext as Application
        val assets = AssetRetriever(app.contentResolver, transport)
        val opener = PublicationOpener(DefaultPublicationParser(app, transport, assets, null))
        suspend fun localBook(uri: Uri): Publication {
            val url = checkNotNull(uri.toAbsoluteUrl())
            val asset = assets.retrieve(url, MediaType.EPUB).getOrElse { error(it.message) }
            return opener.open(asset, allowUserInteraction = false).getOrElse {
                asset.close()
                error(it.message)
            }
        }
        val saved = local?.let { optional { localBook(it) } }
        var onlinePositions: OnlinePositions? = null
        val publication = saved ?: run {
            check(!offline)
            val url = checkNotNull(AbsoluteUrl("$endpoint/manifest/epub"))
            trace("manifest-start")
            val connectivity = app.getSystemService(android.net.ConnectivityManager::class.java)
            if (connectivity?.activeNetwork == null) throw IOException("No active network")
            val manifest = kotlinx.coroutines.withTimeoutOrNull(8000L) {
                transport.fetchString(HttpRequest(url)).getOrElse { error(it.message) }
            } ?: throw java.net.SocketTimeoutException("EPUB manifest")
            transport.setManifest(manifest)
            trace("manifest-end")
            val type = MediaType.READIUM_WEBPUB_MANIFEST
            val resource = StringResource(
                string = manifest,
                source = url,
                properties = Resource.Properties {
                    mediaType = type
                    filename = "manifest.json"
                },
            )
            val asset = ResourceAsset(
                format = Format(
                    specification = FormatSpecification(Specification.Json, Specification.Rwpm),
                    mediaType = type,
                    fileExtension = FileExtension("json"),
                ),
                resource = resource,
            )
            opener.open(asset, allowUserInteraction = false, onCreatePublication = {
                val original = servicesBuilder.positionsServiceFactory
                servicesBuilder.positionsServiceFactory = { context ->
                    val delegate = original?.invoke(context) as? PositionsService
                    OnlinePositions(context.manifest.readingOrder, delegate).also { onlinePositions = it }
                }
            }).getOrElse {
                asset.close()
                error(it.message)
            }
        }
        try {
            check(publication.readingOrder.isNotEmpty())
            if (!privateMode) {
                val key = tocKey(server, chapter.url)
                val count = publication.contentsLinks().size
                if (count > 0) {
                    tocCounts.edit().putInt(key, count).putLong("$key.checked", System.currentTimeMillis()).apply()
                }
            }
            val progress = BookProgress(app, server, endpoint, transport, privateMode, syncLock, scope)
            Book(id, chapter.name, publication, progress, saved != null, chapter.read, onlinePositions)
        } catch (e: Throwable) {
            publication.close()
            throw e
        }
    }

    internal suspend fun openImported(key: String): Book = withContext(Dispatchers.IO) {
        require(key.matches(Regex("[a-f0-9]{64}")))
        val app = context.applicationContext as Application
        val file = app.filesDir.resolve("imports/$key.epub")
        val http = object : HttpClient {
            override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> =
                Try.failure(HttpError.IO(IOException("Offline publication")))
        }
        val assets = AssetRetriever(app.contentResolver, http)
        val opener = PublicationOpener(DefaultPublicationParser(app, http, assets, null))
        val asset = assets.retrieve(checkNotNull(Uri.fromFile(file).toAbsoluteUrl()), MediaType.EPUB)
            .getOrElse { error(it.message) }
        val pub = opener.open(asset, allowUserInteraction = false).getOrElse {
            asset.close()
            error(it.message)
        }
        try {
            require(pub.readingOrder.isNotEmpty())
            val progress = BookProgress(app, null, key, null, incognito.await(null), syncLock, scope)
            val title = app.getSharedPreferences("imports", 0).getString(key, null) ?: "本地电子书"
            if (!progress.privateMode) {
                app.getSharedPreferences("import-recent", 0).edit()
                    .putLong(key, System.currentTimeMillis()).apply()
            }
            Book(-1, title, pub, progress, true, false, null)
        } catch (e: Throwable) {
            pub.close()
            throw e
        }
    }

    internal fun record(book: Book, duration: Long, completed: Boolean) {
        if (book.progress.privateMode || book.id < 0) return
        val now = Clock.System.now()
        scope.launch(Dispatchers.IO) {
            optional {
                if (duration > 0) history.await(HistoryUpdate(book.id, now, duration))
                if (completed && !book.wasRead) update.await(ChapterUpdate(book.id) { read = true })
            }
        }
    }
}

internal data class Book(
    val id: Long,
    val title: String,
    val publication: Publication,
    val progress: BookProgress,
    val downloaded: Boolean,
    val wasRead: Boolean,
    val onlinePositions: OnlinePositions?,
) {
    val outline by lazy { publication.outline() }

    suspend fun warm(href: org.readium.r2.shared.util.Url) {
        if (downloaded || progress.privateMode) return
        optional {
            val resource = publication.get(href) ?: return@optional
            try {
                val length = resource.length().getOrNull()
                if (length != null && length in 1L..524288L) resource.read()
            } finally {
                resource.close()
            }
        }
    }
}

internal suspend fun <T> optional(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

// Adapted from Koharia's KomgaReadiumTransport (Apache-2.0). Limit credentials to this publication.
internal class BookTransport(
    private val server: KomgaServer,
    source: KomgaSource,
    private val endpoint: String,
    private val offline: Boolean,
    cache: okhttp3.Cache?,
) : HttpClient {
    private val client = source.client.newBuilder().followRedirects(false).cache(null)
        .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
    private val cached = cache?.let {
        client.newBuilder().cache(it).addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val vary = response.headers.values("Vary").flatMap { field ->
                field.split(',').map { it.trim().lowercase() }
            }
            val builder = response.newBuilder()
            if (response.code != 200 || response.header("Set-Cookie") != null ||
                vary.any { field -> field !in setOf("accept", "accept-encoding", "accept-language", "origin") }
            ) {
                builder.header("Cache-Control", "no-store")
            } else {
                builder.addHeader("Vary", "X-YueJie-Scope")
                if (response.header("Cache-Control") == null && response.header("Expires") == null &&
                    response.header("Pragma") == null
                ) {
                    builder.header("Cache-Control", "private, max-age=120")
                }
            }
            builder.build()
        }.build()
    }
    var revision = ""
        private set
    fun setManifest(text: String) {
        revision = java.util.UUID.nameUUIDFromBytes(text.toByteArray()).toString()
    }
    fun request(url: String): Request.Builder {
        val address = url.toHttpUrl()
        require(!offline && address.toString().startsWith("$endpoint/"))
        return Request.Builder().url(address).apply { server.authorizationHeader?.let { header("Authorization", it) } }
    }
    suspend fun execute(request: Request): okhttp3.Response {
        val path = request.url.toString().substringBefore('?')
        val content = path.startsWith("$endpoint/resource/") || path == "$endpoint/positions"
        if (cached == null || !content || revision.isEmpty() || request.method != "GET" ||
            request.header("Range") != null || request.header("If-Range") != null || request.url.query != null
        ) {
            return client.newCall(request).await()
        }
        val identity = "${server.id}\n${server.username}\n$endpoint\n$revision"
        val scope = java.util.UUID.nameUUIDFromBytes(identity.toByteArray()).toString()
        val scoped = request.newBuilder().header("X-YueJie-Scope", scope).header("Cache-Control", "max-age=300").build()
        return cached.newCall(scoped).await()
    }

    override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> = try {
        require(request.method.name == "GET" || request.method.name == "HEAD")
        val builder = request(request.url.toString()).method(request.method.name, null)
        request.headers.forEach { (key, values) ->
            if (key.lowercase() in setOf("accept", "range", "if-range")) {
                values.forEach { builder.addHeader(key, it) }
            }
        }
        val response = execute(builder.build())
        val type = response.body.contentType()?.toString()?.let { MediaType(it) }
        if (!response.isSuccessful) {
            response.use { Try.failure(HttpError.ErrorResponse(HttpStatus(it.code), type, ByteArray(0))) }
        } else {
            val metadata = HttpResponse(
                request = request,
                url = request.url,
                statusCode = HttpStatus(response.code),
                headers = response.headers.toMultimap(),
                mediaType = type,
            )
            Try.success(HttpStreamResponse(response = metadata, body = response.body.byteStream()))
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Try.failure(HttpError.IO(IOException(e)))
    }
}
