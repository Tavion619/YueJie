package eu.kanade.tachiyomi.ui.reader.epub

import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.PerResourcePositionsService
import org.readium.r2.shared.publication.services.PositionsService
import org.readium.r2.shared.util.mediatype.MediaType

internal fun betweenPositions(offset: Double, left: Double, right: Double, start: Double, end: Double): Double {
    if (right <= left || end < start) return start
    return start + (end - start) * ((offset - left) / (right - left)).coerceIn(0.0, 1.0)
}

internal fun alignPosition(order: List<Link>, groups: List<List<Locator>>, location: Locator): Locator {
    val i = order.indexOfFirst { it.url() == location.href }
    val offset = location.locations.progression ?: return location
    val points = groups.getOrNull(i) ?: return location
    val j = points.indexOfLast { (it.locations.progression ?: 0.0) <= offset }
    val point = points.getOrNull(j)?.locations ?: return location
    val next = points.getOrNull(j + 1)?.locations
    val start = point.totalProgression ?: return location
    val end = next?.totalProgression ?: groups.getOrNull(i + 1)?.firstOrNull()?.locations?.totalProgression
        ?: if (i == order.lastIndex) 1.0 else start
    val total = betweenPositions(offset, point.progression ?: 0.0, next?.progression ?: 1.0, start, end)
    return location.copy(locations = location.locations.copy(position = point.position, totalProgression = total))
}

// Adapted from Koharia's EpubPositionsController (Apache-2.0).
// Readium calls both positions APIs via runBlocking on the UI thread. Never wait for HTTP there.
internal class OnlinePositions(
    private val order: List<Link>,
    private val source: PositionsService?,
) : PositionsService {
    private val fallback = PerResourcePositionsService(order, MediaType.XHTML)

    @Volatile
    private var index: List<List<Locator>>? = null

    val ready: Boolean get() = index != null

    override suspend fun positionsByReadingOrder(): List<List<Locator>> = index ?: fallback.positionsByReadingOrder()

    suspend fun refresh() {
        val byPath = source?.positions()?.groupBy { resourceKey(it.href.toString()) } ?: return
        if (byPath.isEmpty()) return
        val groups = order.map { link ->
            val url = link.url()
            byPath[resourceKey(url.toString())]?.map { it.copy(href = url) } ?: return
        }
        index = groups
    }

    val count get() = index?.sumOf { it.size } ?: 0

    fun align(location: Locator): Locator {
        return alignPosition(order, index ?: return location, location)
    }

    override fun close() {
        source?.close()
    }
}
