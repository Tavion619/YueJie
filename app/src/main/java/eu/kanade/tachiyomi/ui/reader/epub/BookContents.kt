@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.tachiyomi.source.komga.isKomgaEpub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import tachiyomi.domain.chapter.model.Chapter

internal fun Publication.contentsLinks(): List<Link> = outline().first

internal fun Publication.outline(): Pair<List<Link>, List<Int>> {
    if (tableOfContents.isEmpty()) return readingOrder to List(readingOrder.size) { 0 }
    val links = mutableListOf<Link>()
    val levels = mutableListOf<Int>()
    val stack = ArrayDeque<Pair<Link, Int>>()
    tableOfContents.asReversed().forEach { stack.addLast(it to 0) }
    while (stack.isNotEmpty()) {
        val (link, depth) = stack.removeLast()
        links.add(link)
        levels.add(depth)
        link.children.asReversed().forEach { stack.addLast(it to depth + 1) }
    }
    return links to levels
}

internal fun visibleSections(levels: List<Int>, folded: Set<Int>): List<Int> = buildList {
    var hiddenBelow = Int.MAX_VALUE
    levels.forEachIndexed { index, depth ->
        if (depth <= hiddenBelow) {
            add(index)
            hiddenBelow = if (index in folded) depth else Int.MAX_VALUE
        }
    }
}

internal fun sectionIndex(
    entries: List<Pair<String, String>>,
    path: String?,
    key: (String) -> String = ::resourceKey,
): Int {
    if (path == null) return -1
    val exact = entries.indexOfFirst { it.second == path }
    if (exact >= 0) return exact
    val resource = key(path)
    val fragment = path.substringAfter('#', "")
    val matches = entries.indices.filter { key(entries[it].second) == resource }
    if (fragment.isNotEmpty()) {
        matches.singleOrNull { entries[it].second.substringAfter('#', "") == fragment }?.let { return it }
    }
    return matches.singleOrNull() ?: -1
}

internal fun sectionLabel(number: String, title: String): String {
    val text = title.trim().replace(Regex("\\s+"), " ")
    val prefix = Regex("^(第\\s*[0-9０-９一二三四五六七八九十百千万零〇两]+\\s*章|chapter\\s+\\d+\\b)", RegexOption.IGNORE_CASE)
    if (prefix.containsMatchIn(text)) return text
    return "$number $text".trim()
}

internal class DetailContents(val chapterId: Long) {
    var entries by mutableStateOf<List<Pair<String, String>>?>(null)
    var progress by mutableStateOf<BookProgress?>(null)
    var active by mutableStateOf<String?>(null)
    var fraction by mutableStateOf<Float?>(null)
    var retry by androidx.compose.runtime.mutableIntStateOf(0)
}

internal val LocalDetailContents = androidx.compose.runtime.compositionLocalOf<DetailContents?> { null }

@Composable
internal fun ProvideBookContents(chapter: Chapter?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val shared = if (chapter != null && isKomgaEpub(chapter.url)) {
        val data = remember(chapter.id, chapter.url) { DetailContents(chapter.id) }
        LaunchedEffect(data, data.retry) {
            data.entries = null
            if (data.retry == 0) kotlinx.coroutines.delay(185L)
            data.entries = optional {
                withContext(Dispatchers.IO) {
                    val book = context.appGraph.epubLibrary.open(chapter.mangaId, chapter.id) {}
                    try {
                        val links = book.publication.contentsLinks().map { it.title.orEmpty() to it.url().toString() }
                        withContext(Dispatchers.Main.immediate) { data.progress = book.progress }
                        links
                    } finally {
                        book.publication.close()
                    }
                }
            }.orEmpty()
        }
        androidx.lifecycle.compose.LifecycleResumeEffect(data, data.progress) {
            data.active = data.progress?.currentSection()
            data.fraction = data.progress?.local()?.locations?.totalProgression?.takeIf { it.isFinite() }
                ?.coerceIn(0.0, 1.0)?.toFloat()
            onPauseOrDispose { }
        }
        data
    } else {
        null
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDetailContents provides shared, content = content)
}

private fun BookProgress.currentSection(): String? {
    val resource = local()?.href?.toString() ?: return null
    return lastSection()?.takeIf { resourceKey(it) == resourceKey(resource) } ?: resource
}

@Composable
internal fun BookContents(mangaId: Long, chapter: Chapter, single: Boolean) {
    if (!isKomgaEpub(chapter.url)) return
    val context = LocalContext.current
    val shared = LocalDetailContents.current?.takeIf { it.chapterId == chapter.id }
    var ownLocation by remember(chapter.id) { mutableStateOf<BookProgress?>(null) }
    val location = shared?.progress ?: ownLocation
    var activeHref by remember(chapter.id) { mutableStateOf<String?>(null) }
    var visited by remember(chapter.id) { mutableStateOf(emptySet<String>()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(location) {
        visited = location?.visited().orEmpty()
        val resource = location?.local()?.href?.toString()
        activeHref = location?.lastSection()?.takeIf { resource != null && resourceKey(it) == resourceKey(resource) }
            ?: resource
        onPauseOrDispose { }
    }
    var expanded by remember(chapter.id) { mutableStateOf(single) }
    var entries by remember(chapter.id) { mutableStateOf<List<Pair<String, String>>?>(null) }
    var limit by remember(chapter.id) { mutableStateOf(30) }
    LaunchedEffect(chapter.id, expanded, shared) {
        if (shared != null || !expanded || !entries.isNullOrEmpty()) return@LaunchedEffect
        entries = null
        entries = optional {
            withContext(Dispatchers.IO) {
                val opened = context.appGraph.epubLibrary.open(mangaId, chapter.id) {}
                try {
                    withContext(Dispatchers.Main.immediate) { ownLocation = opened.progress }
                    opened.publication.contentsLinks().mapIndexed { index, link ->
                        (link.title ?: "第 ${index + 1} 节") to link.url().toString()
                    }
                } finally {
                    opened.publication.close()
                }
            }
        }.orEmpty()
    }
    GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.fillMaxWidth()) {
            val list = if (shared != null) shared.entries else entries
            val title = if (single) "书内目录" else chapter.name + " · 目录"
            val suffix = when {
                !expanded -> "展开"
                list == null -> "加载中…"
                list.isEmpty() -> "加载失败，点击重试"
                else -> "${list.size} 节 · 收起"
            }
            Text(
                "$title  ·  $suffix",
                Modifier.fillMaxWidth().clickable {
                    if (shared != null && expanded && list?.isEmpty() == true) shared.retry++ else expanded = !expanded
                }.padding(16.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (expanded && list != null) {
                val active = remember(list, activeHref) { sectionIndex(list, activeHref) }
                list.take(limit).forEachIndexed { index, (titleText, href) ->
                    val name = titleText.ifBlank { "第 ${index + 1} 节" }
                    Text(
                        when {
                            index == active -> "正在读 · $name"
                            href in visited -> "读过 · $name"
                            else -> name
                        },
                        Modifier.fillMaxWidth().clickable {
                            context.startActivity(
                                Intent(context, EpubActivity::class.java)
                                    .putExtra("manga", mangaId)
                                    .putExtra("chapter", chapter.id)
                                    .putExtra("tocHref", href),
                            )
                        }.padding(horizontal = 16.dp, vertical = 14.dp),
                        color = when {
                            index == active -> MaterialTheme.colorScheme.primary
                            href in visited -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                if (list.size > limit) {
                    Text(
                        "展开更多 · 剩余 ${list.size - limit} 节",
                        Modifier.fillMaxWidth().clickable { limit += 30 }.padding(16.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
