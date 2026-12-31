package eu.kanade.tachiyomi.ui.reader.epub

// Keep a per-book fallback separate from the current session.
internal class ReadingPace {
    var previous: Long? = null
    val median get() = if (samples.size >= 3) samples.sorted()[samples.size / 2] else null
    private val samples = ArrayDeque<Long>()
    private var section: String? = null
    private var origin = 0.0
    private var since = 0L

    fun pause() {
        section = null
    }

    fun observe(key: String, position: Double, now: Long) {
        if (!position.isFinite() || position < 0) return
        val distance = position - origin
        if (section == key && distance in 0.0..<1.0) return
        val elapsed = now - since
        if (section == key && distance in 1.0..1.5 && elapsed in 5000L..120000L) {
            if (samples.size == 9) samples.removeFirst()
            samples.addLast((elapsed / distance).toLong())
        }
        section = key
        origin = position
        since = now
    }

    fun minutes(left: Int): Long {
        val ms = median ?: previous?.takeIf { it in 3300L..120000L } ?: 30000L
        return (left.coerceAtLeast(0) * ms + 59999) / 60000
    }

    fun estimate(left: Int, unit: String): String {
        if (left <= 0) return ""
        val learned = samples.size >= 3
        val fallback = previous?.takeIf { it in 3300L..120000L }
        val basis = when {
            learned -> "按本次阅读速度"
            fallback != null -> "按本书历史速度"
            else -> "按每$unit 30 秒"
        }
        return " · 约 ${minutes(left)} 分钟（$basis）"
    }
}
