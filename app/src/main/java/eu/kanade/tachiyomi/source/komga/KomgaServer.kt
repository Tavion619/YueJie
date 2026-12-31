package eu.kanade.tachiyomi.source.komga

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import tachiyomi.core.common.preference.PreferenceStore
import java.util.UUID

/**
 * A Komga server configured by the user. Each server is exposed as a built-in source.
 */
@Serializable
data class KomgaServer(
    val id: String,
    val name: String,
    val url: String,
    val username: String = "",
    val password: String = "",
) {
    val normalizedUrl: String
        get() = url.trim().trimEnd('/')

    val displayName: String
        get() = name.trim().ifBlank { "Komga" }

    /**
     * Stable source id derived from the server UUID, so bookmarking works across restarts.
     */
    val sourceId: Long
        get() = runCatching { UUID.fromString(id).mostSignificantBits and Long.MAX_VALUE }
            .getOrNull()
            ?.takeIf { it != 0L }
            ?: (id.hashCode().toLong() and Long.MAX_VALUE).coerceAtLeast(1L)

    val authorizationHeader: String?
        get() = if (username.isBlank() && password.isBlank()) {
            null
        } else {
            Credentials.basic(username, password, Charsets.UTF_8)
        }
}

/**
 * Persists the Komga server list and exposes it as a flow the source manager can observe.
 */
@Inject
@SingleIn(AppScope::class)
class KomgaServerStore(
    private val preferenceStore: PreferenceStore,
    private val networkHelper: NetworkHelper,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val serversPreference = preferenceStore.getString("komga_servers", "[]")
    internal val lastMedia = preferenceStore.getString("yj_last_media", "")
    internal fun shelfMode(id: String) = preferenceStore.getInt("yj_media_mode_$id", 0)
    internal val progressBars = preferenceStore.getBoolean("yj_shelf_progress", false)
    private val mediaCache = preferenceStore.getString("komga_media_index_v1", "{}")

    private fun KomgaServer.mediaKey() = UUID.nameUUIDFromBytes(
        "$id\n$normalizedUrl\n$username".toByteArray(),
    ).toString()

    private fun indexes(raw: String): Map<String, MediaIndex> = runCatching {
        json.decodeFromString<Map<String, MediaIndex>>(raw)
    }.getOrDefault(emptyMap())

    @Synchronized
    internal fun saveMedia(server: KomgaServer, libraries: List<KomgaMediaLibrary>?, series: Map<String, String>) {
        val valid = getServers().map { it.mediaKey() }.toSet()
        val key = server.mediaKey()
        if (key !in valid) return
        val all = indexes(mediaCache.get()).filterKeys { it in valid }.toMutableMap()
        val names = libraries?.associate { it.id to it.name.trim() } ?: all[key]?.names ?: return
        if (series.values.any { it !in names }) return
        all[key] = MediaIndex(names, series)
        mediaCache.set(json.encodeToString(all.toMap()))
    }
    private val loggedInPreference = preferenceStore.getBoolean("komga_logged_in", false)

    /**
     * Re-evaluate the old exclusion list once: it also contained valid EPUB titles.
     */
    private val unreadableSeriesPreference = preferenceStore.getString("komga_unreadable_series_v2", "")

    /**
     * Komga issues a long lived session cookie after any successful Basic auth. If those cookies
     * (shared with the WebView) were sent along, a later login with wrong credentials would still
     * succeed through the old session, so credential checks must never use cookies or cached responses.
     */
    private val authClient: OkHttpClient by lazy {
        networkHelper.client.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .build()
    }

    val servers: Flow<List<KomgaServer>> = serversPreference.changes().map(::decode)

    internal val media = combine(servers, mediaCache.changes()) { configured, raw ->
        val saved = indexes(raw)
        configured.mapNotNull { server ->
            val key = server.mediaKey()
            val index = saved[key] ?: return@mapNotNull null
            server.sourceId to MediaIndex(
                index.names.mapKeys { "$key:${it.key}" },
                index.series.mapValues { "$key:${it.value}" },
            )
        }.toMap()
    }.distinctUntilChanged()

    /**
     * Whether the app has been unlocked through a successful Komga login.
     */
    val isLoggedIn: Flow<Boolean> = combine(servers, loggedInPreference.changes()) { list, loggedIn ->
        loggedIn && list.isNotEmpty()
    }.distinctUntilChanged()

    fun getServers(): List<KomgaServer> = decode(serversPreference.get())

    fun isLoggedIn(): Boolean = loggedInPreference.get() && getServers().isNotEmpty()

    @Synchronized
    fun save(server: KomgaServer) {
        val updated = getServers().filterNot { it.id == server.id } + server
        persist(updated)
    }

    @Synchronized
    fun delete(serverId: String) {
        val updated = getServers().filterNot { it.id == serverId }
        persist(updated)
    }

    private fun persist(servers: List<KomgaServer>) {
        val encoded = servers.map { it.copy(password = KomgaSecretCipher.encrypt(it.password)) }
        serversPreference.set(json.encodeToString(encoded))
    }

    fun logout() {
        loggedInPreference.set(false)
    }

    @Synchronized
    fun isSeriesMarkedUnreadable(sourceId: Long, url: String): Boolean {
        val key = unreadableSeriesKey(sourceId, url)
        return unreadableSeriesPreference.get().lineSequence().any { it == key }
    }

    @Synchronized
    fun markSeriesUnreadable(sourceId: Long, url: String) {
        val key = unreadableSeriesKey(sourceId, url)
        val keys = unreadableSeriesPreference.get().lineSequence().filter { it.isNotBlank() }.toMutableSet()
        if (keys.add(key)) unreadableSeriesPreference.set(keys.joinToString("\n"))
    }

    @Synchronized
    fun clearSeriesUnreadable(sourceId: Long, url: String) {
        val key = unreadableSeriesKey(sourceId, url)
        val keys = unreadableSeriesPreference.get().lineSequence().filter { it.isNotBlank() }.toMutableSet()
        if (keys.remove(key)) unreadableSeriesPreference.set(keys.joinToString("\n"))
    }

    private fun unreadableSeriesKey(sourceId: Long, url: String): String = "$sourceId|${url.trimEnd('/')}"

    /**
     * Verifies the credentials against the server and only persists them (and unlocks the app) on success.
     * An existing server with the same address keeps its id so library entries stay linked.
     */
    suspend fun login(url: String, username: String, password: String): Result<Unit> {
        val normalizedUrl = url.trim().trimEnd('/')
        val existing = getServers().firstOrNull {
            it.normalizedUrl.equals(normalizedUrl, ignoreCase = true)
        }
        val candidate = KomgaServer(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = existing?.name?.takeIf { it.isNotBlank() }
                ?: normalizedUrl.substringAfter("://").substringBefore('/').ifBlank { "Komga" },
            url = normalizedUrl,
            username = username.trim(),
            password = password,
        )
        return testConnection(candidate).map {
            save(candidate)
            loggedInPreference.set(true)
        }
    }

    /**
     * Checks the credentials against `/api/v2/users/me` and returns the logged in email on success.
     */
    suspend fun testConnection(server: KomgaServer): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${server.normalizedUrl}/api/v2/users/me"
            val request = Request.Builder()
                .url(url)
                .apply {
                    server.authorizationHeader?.let { header("Authorization", it) }
                }
                .cacheControl(CacheControl.Builder().noCache().noStore().build())
                .build()
            authClient.newCall(request).awaitSuccess().use { response ->
                val body = response.body.string()
                runCatching { json.decodeFromString(KomgaUserDto.serializer(), body).email }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: server.username
            }
        }
    }

    private fun decode(raw: String): List<KomgaServer> = runCatching {
        json.decodeFromString<List<KomgaServer>>(raw)
            .map { it.copy(password = KomgaSecretCipher.decrypt(it.password)) }
    }.getOrElse { emptyList() }
}
