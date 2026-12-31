package eu.kanade.tachiyomi.ui.reader.epub

internal fun weightedProgress(parts: List<Double>, sizes: List<Int>): Double {
    require(parts.size == sizes.size)
    if (parts.isEmpty()) return 0.0
    val weighted = sizes.all { it > 0 }
    val total = if (weighted) sizes.sumOf { it.toDouble() } else parts.size.toDouble()
    return parts.indices.sumOf { index ->
        val weight = if (weighted) sizes[index] else 1
        (parts[index].takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 1.0) * weight
    } / total
}
