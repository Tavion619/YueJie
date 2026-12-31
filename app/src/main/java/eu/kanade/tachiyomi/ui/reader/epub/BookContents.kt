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

internal fun Publication.contentsLinks(): List<Link> {
    fun flatten(links: List<Link>): List<Link> = links.flatMap { listOf(it) + flatten(it.children) }
    return flatten(tableOfContents).ifEmpty { readingOrder }
}

@Composable
internal fun BookContents(mangaId: Long, chapter: Chapter, single: Boolean) {
    if (!isKomgaEpub(chapter.url)) return
    val context = LocalContext.current
    var location by remember(chapter.id) { mutableStateOf<BookProgress?>(null) }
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
    LaunchedEffect(chapter.id, expanded) {
        if (!expanded || !entries.isNullOrEmpty()) return@LaunchedEffect
        entries = null
        entries = optional {
            withContext(Dispatchers.IO) {
                val opened = context.appGraph.epubLibrary.open(mangaId, chapter.id) {}
                try {
                    withContext(Dispatchers.Main.immediate) { location = opened.progress }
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
            val list = entries
            val title = if (single) "书内目录" else chapter.name + " · 目录"
            val suffix = when {
                !expanded -> "展开"
                list == null -> "加载中…"
                list.isEmpty() -> "加载失败，点击重试"
                else -> "${list.size} 节 · 收起"
            }
            Text(
                "$title  ·  $suffix",
                Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (expanded && list != null) {
                val active =
                    activeHref?.let { path ->
                        val exact = list.indexOfFirst { it.second == path }
                        if (exact >= 0) {
                            exact
                        } else {
                            list.indices.singleOrNull {
                                resourceKey(list[it].second) == resourceKey(path)
                            }
                        }
                    } ?: -1
                list.take(limit).forEachIndexed { index, (name, href) ->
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
