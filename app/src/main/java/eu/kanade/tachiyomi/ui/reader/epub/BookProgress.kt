package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.source.komga.KomgaServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import mihon.app.di.appGraph
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.Url
import java.time.Instant
import java.util.UUID
import eu.kanade.tachiyomi.R as AppR

internal fun nextProgressTime(now: Long, previous: Long) = maxOf(now, previous + 1L)

internal fun resourceKey(path: String) = Uri.decode(
    path.substringBefore('#').substringBefore('?').substringAfter("/resource/").trimStart('/'),
)

internal fun Locator.forBook(publication: Publication): Locator? {
    val key = resourceKey(href.toString())
    val link = publication.readingOrder.firstOrNull { resourceKey(it.url().toString()) == key } ?: return null
    return copy(href = link.url())
}

internal class BookProgress(
    private val context: Context,
    private val server: KomgaServer?,
    private val endpoint: String,
    private val network: BookTransport?,
    val privateMode: Boolean,
    private val lock: Mutex,
    private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("epub-locations", Context.MODE_PRIVATE)
    private val transport get() = checkNotNull(network)
    val key = UUID.nameUUIDFromBytes("${server?.id}\n${server?.username}\n$endpoint".toByteArray()).toString()
    val layoutRevision = network?.revision ?: endpoint
    private val seamKey = "$key.seam"

    fun visited(): Set<String> = if (privateMode) emptySet() else prefs.getStringSet("$key.visited", null).orEmpty()

    fun lastSection(): String? = if (privateMode) null else prefs.getString("$key.section", null)

    fun recordSection(href: String) {
        if (privateMode || href == lastSection()) return
        val editor = prefs.edit().putString("$key.section", href)
        val previous = visited()
        if (href !in previous) editor.putStringSet("$key.visited", previous + href)
        editor.apply()
    }

    fun weight() = if (privateMode) 0 else prefs.getInt("$key.positions", 0)

    fun rememberWeight(count: Int) {
        if (!privateMode && count > 0 && weight() != count) prefs.edit().putInt("$key.positions", count).apply()
    }

    fun saveSeam(value: Pair<Int, Float>?) {
        if (!privateMode) prefs.edit().putString(seamKey, value?.let { "${it.first}:${it.second}" }).apply()
    }

    fun seam(): Pair<Int, Float>? {
        if (privateMode) return null
        val s = prefs.getString(seamKey, null) ?: return null
        return (s.substringBefore(':').toIntOrNull() ?: return null) to
            (s.substringAfter(':').toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null)
    }
    private val device = prefs.getString("device", null) ?: UUID.randomUUID().toString().also {
        if (!privateMode) prefs.edit().putString("device", it).apply()
    }
    private var positions: Map<String, List<Locator>>? = null
    val status =
        MutableStateFlow(
            if (privateMode) context.getString(AppR.string.yj_status_0) else context.getString(AppR.string.yj_status_1),
        )
    val conflict = MutableStateFlow<Locator?>(null)

    @Volatile private var remoteReady = false

    @Volatile private var baseline: String? = null
    private val revisionKey = "$key.revision"

    private fun acceptRemote(remote: Locator) {
        val revision = baseline ?: return
        val time = Instant.parse(revision).toEpochMilli()
        prefs.edit().remove(seamKey).remove("$key.section").putString(key, remote.toJSON().toString())
            .putString(revisionKey, revision).putLong("$key.time", time).remove("$key.pending").apply()
        conflict.value = null
        remoteReady = true
        status.value = context.getString(AppR.string.yj_status_2)
    }

    fun chooseRemote(go: (Locator) -> Boolean) {
        val remote = conflict.value ?: return
        if (currentAccount() && go(remote)) acceptRemote(remote)
    }

    fun chooseLocal(locator: Locator) {
        if (conflict.value == null || !currentAccount()) return
        conflict.value = null
        remoteReady = true
        prefs.edit().putString(revisionKey, baseline).apply()
        save(locator, force = true)
    }
    private fun currentAccount() = server != null && context.appGraph.komgaServerStore.isLoggedIn() &&
        context.appGraph.komgaServerStore.getServers().contains(server) &&
        !context.appGraph.basePreferences.downloadedOnly.get()

    private suspend fun remote(): JSONObject {
        check(currentAccount())
        return transport.execute(transport.request("$endpoint/progression").build()).use {
            check(it.isSuccessful)
            val text = it.body.string().trim()
            if (text.isEmpty() || text == "\"\"") JSONObject() else JSONObject(text)
        }
    }

    fun local(): Locator? = if (privateMode) {
        null
    } else {
        runCatching {
            Locator.fromJSON(JSONObject(prefs.getString(key, null)!!))
        }.getOrNull()
    }

    // Resolve on the main thread alongside save(); only the network work runs on IO.
    suspend fun restore(publication: Publication, canMove: () -> Boolean): Locator? {
        if (privateMode || network == null) return null
        val response = kotlinx.coroutines.withContext(Dispatchers.IO) {
            withTimeoutOrNull(2500) { optional { remote() } }
        } ?: return null
        if (!currentAccount()) return null
        val local = local()?.forBook(publication)
        val modified = response.optString("modified")
        val remote = response.optJSONObject("locator")?.let { Locator.fromJSON(it) }?.forBook(publication)
        val time = runCatching { Instant.parse(modified).toEpochMilli() }.getOrDefault(0L)
        remoteReady = false
        baseline = modified
        val pending = prefs.getBoolean("$key.pending", false)
        val known = prefs.getString(revisionKey, null)
        if (response.has("locator") && (remote == null || time <= 0L)) {
            status.value = context.getString(AppR.string.yj_status_3)
            return null
        }
        if (remote == null && !known.isNullOrEmpty()) {
            status.value = context.getString(AppR.string.yj_status_4)
            return null
        }
        if (remote != null) {
            val newer = !pending && (local == null || time > prefs.getLong("$key.time", 0))
            if (requiresChoice(pending, known, modified, newer, canMove())) {
                conflict.value = remote
                status.value = context.getString(AppR.string.yj_status_5)
                return null
            }
            if (newer) {
                acceptRemote(remote)
                return remote
            }
        }
        prefs.edit().putString(revisionKey, modified).apply()
        remoteReady = true
        if (pending && local != null) push(local, prefs.getLong("$key.time", 0))
        return null
    }

    internal fun hasPending() = !privateMode && network != null && prefs.getBoolean("$key.pending", false)

    internal fun observePending(wake: () -> Unit): () -> Unit {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == "$key.pending") wake()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    suspend fun retryPending(publication: Publication) {
        if (privateMode || network == null || conflict.value != null || !currentAccount()) return
        if (!prefs.getBoolean("$key.pending", false) || lock.isLocked) return
        if (remoteReady) {
            val time = prefs.getLong("$key.time", 0)
            local()?.forBook(publication)?.let { push(it, time) }
        } else {
            // A reconnect must never move an active reader or bypass a changed revision.
            restore(publication) { false }
        }
    }

    fun save(locator: Locator, force: Boolean = false) {
        if (privateMode) return
        val text = locator.toJSON().toString()
        if (!force && text == prefs.getString(key, null)) return
        val now = nextProgressTime(System.currentTimeMillis(), prefs.getLong("$key.time", 0))
        prefs.edit().putString(key, text).putLong("$key.time", now).putBoolean("$key.pending", network != null).apply()
        if (conflict.value != null) return
        status.value =
            if (network != null &&
                !remoteReady
            ) {
                context.getString(AppR.string.yj_status_6)
            } else {
                context.getString(AppR.string.yj_status_7)
            }
        push(locator, now)
    }

    private fun push(locator: Locator, time: Long) {
        if (!remoteReady || !currentAccount()) return
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                if (time != prefs.getLong("$key.time", 0)) return@withLock
                val success = optional {
                    val all =
                        positions
                            ?: transport.execute(transport.request("$endpoint/positions").build()).use { response ->
                                check(response.isSuccessful)
                                val array = JSONObject(response.body.string()).getJSONArray("positions")
                                (0 until array.length()).mapNotNull { Locator.fromJSON(array.optJSONObject(it)) }
                                    .groupBy { resourceKey(it.href.toString()) }.also { positions = it }
                            }
                    val entries = all[resourceKey(locator.href.toString())].orEmpty()
                    val offset = locator.locations.progression ?: 0.0
                    val anchor =
                        entries.filter { (it.locations.progression ?: 0.0) <= offset }.maxByOrNull {
                            it.locations.progression
                                ?: 0.0
                        }
                            ?: entries.firstOrNull()
                    val path = locator.href.toString().substringAfter("/resource/").trimStart('/')
                    val href = anchor?.href ?: checkNotNull(Url(path))
                    val location = locator.copy(
                        href = href,
                        locations = anchor?.locations?.copy(
                            progression = offset,
                            totalProgression = locator.locations.totalProgression ?: anchor.locations.totalProgression,
                        ) ?: locator.locations,
                    ).toJSON()
                    val locations =
                        location.optJSONObject("locations") ?: JSONObject().also { location.put("locations", it) }
                    if (!locations.has("fragments")) locations.put("fragments", JSONArray())
                    val latest = remote().optString("modified")
                    if (!remoteReady || !sameRevision(baseline, latest)) {
                        remoteReady = false
                        status.value = context.getString(AppR.string.yj_status_8)
                        return@optional false
                    }
                    check(currentAccount() && time == prefs.getLong("$key.time", 0))
                    val timestamp = Instant.ofEpochMilli(time).toString()
                    val payload = JSONObject().put("device", JSONObject().put("id", device).put("name", "YueJie"))
                        .put("locator", location).put("modified", timestamp)
                    val req = transport.request(
                        "$endpoint/progression",
                    ).put(payload.toString().toRequestBody("application/json".toMediaType())).build()
                    if (!currentAccount() || conflict.value != null || time != prefs.getLong("$key.time", 0)) {
                        return@optional false
                    }
                    transport.execute(req).use { check(it.isSuccessful) }
                    baseline = timestamp
                    prefs.edit().putString(revisionKey, timestamp).apply()
                    true
                }
                // Serialize the final compare-and-clear with save() on the main thread.
                kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                    if (success == false || !currentAccount() || conflict.value != null ||
                        time != prefs.getLong("$key.time", 0)
                    ) {
                        return@withContext
                    }
                    if (success == true) prefs.edit().remove("$key.pending").apply()
                    status.value =
                        if (success ==
                            true
                        ) {
                            context.getString(AppR.string.yj_status_9)
                        } else {
                            context.getString(AppR.string.yj_status_6)
                        }
                }
            }
        }
    }
}
