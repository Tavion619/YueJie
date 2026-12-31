@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package eu.kanade.tachiyomi.ui.reader.epub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.glass.GlassAlertDialog
import eu.kanade.presentation.glass.GlassChip
import eu.kanade.presentation.glass.glassInput
import eu.kanade.presentation.glass.glassInputColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.util.getOrElse
import tachiyomi.presentation.core.glass.GlassSlider
import tachiyomi.presentation.core.glass.GlassThumb
import tachiyomi.presentation.core.glass.glassSliderColors
import java.util.UUID
import eu.kanade.tachiyomi.R as AppR

internal fun splitReadingDays(
    ms: Long,
    end: java.time.Instant = java.time.Instant.now(),
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
): Map<String, Long> = buildMap {
    var cursor = end.minusMillis(ms)
    while (cursor < end) {
        val date = cursor.atZone(zone).toLocalDate()
        val limit = minOf(end, date.plusDays(1).atStartOfDay(zone).toInstant())
        val span = limit.toEpochMilli() - cursor.toEpochMilli()
        if (span > 0) put("day.$date", span)
        cursor = limit
    }
}

internal class ReadingDesk(
    private val context: Context,
    private val book: Book,
    private val nav: EpubNavigatorFragment,
    private val scope: CoroutineScope,
    private val show: () -> Unit,
) : ActionMode.Callback {
    private data class Mark(val id: String, val loc: Locator, val note: String)
    private val prefs = context.getSharedPreferences("reader-${book.progress.key}", 0)
    private val hidden = book.progress.privateMode
    private val marks = mutableStateListOf<Mark>()
    private var editing by mutableStateOf<Mark?>(null)
    private var draft by mutableStateOf("")
    private var tab by mutableStateOf(0)
    private var addingBookmark: kotlinx.coroutines.Job? = null
    private var lastBookmark: Locator? = null
    private var bookmarkTime = 0L
    private var query by mutableStateOf("")
    private var action: ActionMode? = null
    val selecting get() = action != null
    private var duration by mutableStateOf(if (hidden) 0L else prefs.getLong("time", 0))
    private val visits = if (hidden) 0 else prefs.getInt("visits", 0) + 1

    init {
        if (!hidden) {
            prefs.edit().putInt("visits", visits).apply()
            val data = runCatching { JSONArray(prefs.getString("marks", "[]")) }.getOrDefault(JSONArray())
            repeat(data.length()) { i ->
                val obj = data.optJSONObject(i) ?: return@repeat
                val loc = Locator.fromJSON(obj.optJSONObject("loc"))?.forBook(book.publication) ?: return@repeat
                marks.add(Mark(obj.optString("id"), loc, obj.optString("note")))
            }
            render()
        }
    }

    private var markQuery by mutableStateOf("")
    private fun day() = "day." + java.time.LocalDate.now()
    fun record(ms: Long) {
        if (hidden || ms <= 0) return
        duration += ms
        val editor = prefs.edit().putLong("time", duration)
        splitReadingDays(ms).forEach { (key, value) -> editor.putLong(key, prefs.getLong(key, 0) + value) }
        editor.apply()
    }

    private fun render() {
        val decorations = marks.filter { it.loc.text.highlight != null }.map {
            Decoration(it.id, it.loc, Decoration.Style.Highlight(0xffffc14d.toInt()))
        }
        scope.launch { optional { nav.applyDecorations(decorations, "notes") } }
    }

    private fun update(mark: Mark, delete: Boolean = false) {
        if (hidden) return
        marks.removeAll { it.id == mark.id }
        if (!delete) marks.add(0, mark)
        val json = JSONArray()
        marks.forEach { json.put(JSONObject().put("id", it.id).put("loc", it.loc.toJSON()).put("note", it.note)) }
        prefs.edit().putString("marks", json.toString()).apply()
        editing = null
        render()
    }

    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        action = mode
        menu.add(0, 1, 0, context.getString(AppR.string.yj_readingdesk0))
        if (!hidden) {
            menu.add(0, 2, 1, context.getString(AppR.string.yj_readingdesk1))
            menu.add(0, 3, 2, context.getString(AppR.string.yj_readingdesk2))
        }
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false
    override fun onDestroyActionMode(mode: ActionMode) {
        action = null
        nav.clearSelection()
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        scope.launch {
            val loc = optional { nav.currentSelection()?.locator } ?: return@launch
            if (mode !== action) return@launch
            val text = loc.text.highlight ?: return@launch
            val mark = Mark(UUID.randomUUID().toString(), loc, "")
            when (item.itemId) {
                1 -> context.getSystemService(
                    ClipboardManager::class.java,
                )?.setPrimaryClip(ClipData.newPlainText("阅界", text))
                2 -> update(mark)
                3 -> {
                    tab = 0
                    editing = mark
                    draft = ""
                    show()
                }
            }
            mode.finish()
        }
        return true
    }

    @Composable
    fun Panel(
        loc: Locator,
        sectionTitle: String?,
        elapsed: Long,
        info: Boolean,
        infoMask: Int,
        changeInfo: (Int) -> Unit,
        toggle: () -> Unit,
        speed: Float,
        changeSpeed: (Float) -> Unit,
        scroll: Boolean,
        play: () -> Unit,
        go: (Locator) -> Unit,
    ) {
        var removed by remember { mutableStateOf<Mark?>(null) }
        LaunchedEffect(removed) {
            if (removed != null) {
                kotlinx.coroutines.delay(6000)
                removed = null
            }
        }
        Column(Modifier.heightIn(max = 350.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    context.getString(AppR.string.yj_readingdesk3),
                    context.getString(AppR.string.yj_readingdesk4),
                    context.getString(AppR.string.yj_readingdesk5),
                ).forEachIndexed {
                        i,
                        title,
                    ->
                    GlassChip(title, selected = tab == i) { tab = i }
                }
            }
            when (tab) {
                0 -> {
                    val item = editing
                    if (hidden) {
                        Text(context.getString(AppR.string.yj_readingdesk6))
                    } else if (item != null) {
                        Text(item.loc.text.highlight ?: item.loc.title.orEmpty(), maxLines = 2)
                        OutlinedTextField(
                            draft,
                            {
                                draft = it.take(4000)
                            },
                            label = { Text(context.getString(AppR.string.yj_readingdesk7)) },
                            maxLines = 3,
                            modifier = androidx.compose.ui.Modifier.glassInput(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            colors = glassInputColors(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassChip(context.getString(AppR.string.yj_readingdesk8)) {
                                update(item.copy(note = draft))
                            }
                            GlassChip(context.getString(AppR.string.yj_readingdesk9)) { editing = null }
                            if (item in marks) {
                                var confirm by remember(item.id) { mutableStateOf(false) }
                                GlassChip(context.getString(AppR.string.yj_readingdesk10)) { confirm = true }
                                if (confirm) {
                                    GlassAlertDialog(
                                        onDismissRequest = { confirm = false },
                                        title = { Text(context.getString(AppR.string.yj_readingdesk11)) },
                                        text = { Text(context.getString(AppR.string.yj_readingdesk12)) },
                                        confirmButton = {
                                            GlassChip(context.getString(AppR.string.yj_readingdesk13)) {
                                                update(item, true)
                                                removed = item
                                            }
                                        },
                                        dismissButton = {
                                            GlassChip(context.getString(AppR.string.yj_readingdesk14)) {
                                                confirm =
                                                    false
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        GlassChip(context.getString(AppR.string.yj_readingdesk15)) {
                            if (addingBookmark?.isActive == true) return@GlassChip
                            addingBookmark = scope.launch {
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (lastBookmark == loc && now - bookmarkTime < 700L) return@launch
                                lastBookmark = loc
                                bookmarkTime = now
                                val title =
                                    sectionTitle ?: loc.title ?: context.getString(AppR.string.yj_bookmark_title)
                                val snippet = optional {
                                    nav.evaluateJavascript(
                                        """(()=>{const r=document.caretRangeFromPoint(innerWidth*.12,innerHeight*.12);return r?.startContainer?.textContent?.slice(r.startOffset,r.startOffset+48).trim()||''})()""",
                                    )
                                }.orEmpty().take(48).dropLastWhile { it.isHighSurrogate() }
                                val label = listOf(title, snippet).filter { it.isNotBlank() }.joinToString(" · ")
                                update(Mark(UUID.randomUUID().toString(), loc.copy(title = label), ""))
                            }
                        }
                        if (marks.isNotEmpty()) {
                            val exporter = androidx.activity.compose.rememberLauncherForActivityResult(
                                androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain"),
                            ) { uri ->
                                if (uri != null) {
                                    val snapshot = marks.toList()
                                    scope.launch {
                                        val ok = optional {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                checkNotNull(
                                                    context.contentResolver.openOutputStream(uri),
                                                ).bufferedWriter().use { out ->
                                                    snapshot.forEach { mark ->
                                                        out.appendLine(mark.loc.title ?: "书签")
                                                        mark.loc.text.highlight?.let { out.appendLine(it) }
                                                        out.appendLine(mark.note).appendLine()
                                                    }
                                                }
                                                true
                                            }
                                        }
                                        android.widget.Toast.makeText(
                                            context,
                                            if (ok ==
                                                true
                                            ) {
                                                "导出完成"
                                            } else {
                                                "导出失败"
                                            },
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    markQuery,
                                    {
                                        markQuery = it.take(100)
                                    },
                                    Modifier.weight(1f).glassInput(),
                                    label = {
                                        Text(context.getString(AppR.string.yj_mark_filter), maxLines = 1)
                                    },
                                    singleLine = true,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                    colors = glassInputColors(),
                                )
                                GlassChip(context.getString(AppR.string.yj_readingdesk16)) {
                                    exporter.launch("阅界-书签与笔记.txt")
                                }
                            }
                        }
                        removed?.let { mark ->
                            GlassChip(context.getString(AppR.string.yj_undo_mark)) {
                                removed = null
                                update(mark)
                            }
                        }
                        if (marks.isEmpty()) {
                            Text(
                                context.getString(AppR.string.yj_mark_hint),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        LazyColumn {
                            items(
                                marks.filter { m ->
                                    markQuery.isBlank() ||
                                        listOfNotNull(m.loc.title, m.loc.text.highlight, m.note).any {
                                            it.contains(markQuery.trim(), true)
                                        }
                                },
                                key = { it.id },
                            ) { mark ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                    val label = mark.loc.text.highlight ?: mark.loc.title ?: "书签"
                                    val p = ((mark.loc.locations.totalProgression ?: 0.0) * 1000).toInt() / 10.0
                                    Text(
                                        "$p%  $label\n${mark.note}".trim(),
                                        Modifier.weight(1f).clickable {
                                            go(mark.loc)
                                        },
                                        maxLines = 3,
                                    )
                                    GlassChip(context.getString(AppR.string.yj_readingdesk17)) {
                                        editing = mark
                                        draft = mark.note
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> Search(go)
                else -> {
                    if (!hidden) {
                        val today = day()
                        val session = splitReadingDays(elapsed)
                        val days = (prefs.all.keys.filter { it.startsWith("day.") }.toSet() + session.keys).size
                        val todayMs = prefs.getLong(today, 0) + (session[today] ?: 0L)
                        Text("本书今日 ${todayMs / 60000} 分钟 · 阅读 $days 天")
                    }
                    if (!hidden) Text("本书累计 ${(duration + elapsed) / 60000} 分钟 · 打开 $visits 次 · ${marks.size} 条标记")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GlassChip(context.getString(AppR.string.yj_readingdesk18), selected = info, onClick = toggle)
                        if (info) {
                            listOf(
                                context.getString(AppR.string.yj_readingdesk19),
                                context.getString(AppR.string.yj_readingdesk20),
                                context.getString(AppR.string.yj_readingdesk21),
                                context.getString(AppR.string.yj_readingdesk22),
                            ).forEachIndexed {
                                    index,
                                    title,
                                ->
                                val bit = 1 shl index
                                GlassChip(title, selected = infoMask and bit != 0) {
                                    val next = infoMask xor bit
                                    if (next == 0) toggle() else changeInfo(next)
                                }
                            }
                        }
                    }
                    if (scroll) {
                        Text("自动滚动 · ${speed.toInt()} dp/秒 · 触屏暂停")
                        GlassSlider(
                            speed,
                            changeSpeed,
                            valueRange = 6f..90f,
                        )
                        GlassChip(if (stopMinutes == 0) "定时停止：关闭" else "定时停止：$stopMinutes 分钟") {
                            stopMinutes = when (stopMinutes) {
                                0 -> 15
                                15 -> 30
                                30 -> 60
                                else -> 0
                            }
                        }
                        GlassChip(context.getString(AppR.string.yj_readingdesk23), onClick = play)
                    } else {
                        Text("切换到滚动模式可自动阅读")
                    }
                }
            }
        }
    }

    // Keep results only for this open book. Leaving the panel cancels unfinished IO.
    var stopMinutes by mutableStateOf(0)
        private set
    private val hits = mutableStateListOf<Locator>()
    private var status by mutableStateOf("")
    private var resultTerm by mutableStateOf("")
    private var resultList by mutableStateOf(androidx.compose.foundation.lazy.LazyListState())

    @Composable
    private fun Search(go: (Locator) -> Unit) {
        var term by remember { mutableStateOf("") }
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose {
                if (term.isNotEmpty()) status = "已停止"
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                query,
                {
                    query = it.take(100)
                    if (term.isNotEmpty() && query.trim() != term) {
                        term = ""
                        status = "已停止"
                    }
                },
                Modifier.weight(1f).glassInput(),
                singleLine = true,
                label = { Text("搜索正文") },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                colors = glassInputColors(),
            )
            GlassChip(if (term.isNotEmpty()) "停止" else "搜索") {
                if (term.isNotEmpty()) {
                    status = "已停止"
                    term = ""
                } else {
                    term = query.trim()
                    if (term.isBlank()) status = "请输入关键词"
                }
            }
        }
        LaunchedEffect(term) {
            if (term.isEmpty()) return@LaunchedEffect
            hits.clear()
            resultTerm = term
            resultList = androidx.compose.foundation.lazy.LazyListState()
            status = "搜索中…"
            val ok = optional {
                val search = withContext(Dispatchers.IO) { book.publication.search(term) } ?: error("search")
                try {
                    while (hits.size < 500) {
                        ensureActive()
                        val page = withContext(Dispatchers.IO) { search.next().getOrElse { error("search") } } ?: break
                        ensureActive()
                        hits.addAll(page.locators.take(500 - hits.size))
                        status = "搜索中… ${hits.size}"
                        kotlinx.coroutines.yield()
                    }
                } finally {
                    search.close()
                }
                true
            }
            status = when {
                ok != true -> "搜索中断，请检查书籍或网络"
                hits.size >= 500 -> "仅显示前 500 条，请缩小范围"
                else -> "搜索完成"
            }
            term = ""
        }
        val prefix = if (resultTerm.isNotEmpty() && resultTerm != query.trim()) "「${resultTerm.take(12)}」" else ""
        Text("$prefix${hits.size} 条 · $status", style = MaterialTheme.typography.labelMedium)
        LazyColumn(state = resultList) {
            items(hits) { hit ->
                val accent = MaterialTheme.colorScheme.primary
                val excerpt = androidx.compose.ui.text.buildAnnotatedString {
                    val before = hit.text.before.orEmpty()
                    val after = hit.text.after.orEmpty()
                    // Some books return the entire chapter prefix. Trim only the preview, not the locator.
                    val left = before.takeLast(18).dropWhile { it.isLowSurrogate() }
                    val right = after.take(36).dropLastWhile { it.isHighSurrogate() }
                    if (left.length < before.length) append("…")
                    append(left.replace('\n', ' ').replace('\r', ' '))
                    pushStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = accent,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        ),
                    )
                    append(hit.text.highlight.orEmpty())
                    pop()
                    append(right.replace('\n', ' ').replace('\r', ' '))
                    if (right.length < after.length) append("…")
                }
                Text(excerpt, Modifier.fillMaxWidth().clickable { go(hit) }.padding(vertical = 8.dp), maxLines = 3)
            }
        }
    }
}
