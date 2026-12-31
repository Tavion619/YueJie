package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.glass.GlassAlertDialog
import eu.kanade.presentation.glass.GlassChip
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.glassInput
import eu.kanade.presentation.glass.glassInputColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import eu.kanade.tachiyomi.R as AppR

@Composable
internal fun ImportShelf() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("imports", 0) }
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(prefs.all) }
    val launchGate = eu.kanade.tachiyomi.ui.reader.rememberReaderLaunchGate()
    fun open(id: String) = launchGate.launch {
        context.startActivity(Intent(context, EpubActivity::class.java).putExtra("localBook", id))
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { selected ->
        val files = selected.distinct()
        if (files.isNotEmpty() && !busy) {
            scope.launch {
                busy = true
                var success = 0
                var single: String? = null
                try {
                    files.forEachIndexed { index, uri ->
                        status = context.getString(AppR.string.yj_importshelf0) + " ${index + 1}/${files.size}"
                        val id = withContext(Dispatchers.IO) { optional { importBook(context, uri) } }
                        if (id != null) {
                            success++
                            single = id
                        }
                    }
                } finally {
                    list = prefs.all
                    busy = false
                }
                if (files.size == 1) {
                    status = if (single == null) context.getString(AppR.string.yj_importshelf1) else ""
                    single?.let { open(it) }
                } else {
                    status = context.getString(AppR.string.yj_batch_result, success, files.size - success)
                    expanded = true
                }
            }
        }
    }
    GlassSurface(Modifier.fillMaxWidth(), fill = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip(context.getString(AppR.string.yj_shelf, list.size), selected = expanded) {
                    expanded = !expanded
                }
                GlassChip(context.getString(AppR.string.yj_importshelf2)) { if (!busy) picker.launch(arrayOf("*/*")) }
            }
            Text(
                status.ifBlank {
                    context.getString(AppR.string.yj_importshelf3)
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (expanded) {
                val recent = remember { context.getSharedPreferences("import-recent", 0) }
                var dates by remember { mutableStateOf(recent.all) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                    dates = recent.all
                    onPauseOrDispose { }
                }
                var query by remember { mutableStateOf("") }
                var selected by remember { mutableStateOf<String?>(null) }
                var name by remember { mutableStateOf("") }
                var removing by remember { mutableStateOf(false) }
                androidx.compose.material3.OutlinedTextField(
                    query,
                    {
                        query = it
                    },
                    Modifier.fillMaxWidth().glassInput(),
                    singleLine = true,
                    placeholder = { Text(context.getString(AppR.string.yj_importshelf4)) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    colors = glassInputColors(),
                )
                val ordered = remember(list, dates) {
                    list.entries.sortedWith(
                        compareByDescending<Map.Entry<String, *>> {
                            dates[it.key] as? Long ?: 0L
                        }.thenBy { it.value.toString() },
                    )
                }
                val matches = remember(ordered, query) {
                    val term = query.trim()
                    ordered.filter { it.value.toString().contains(term, true) }
                }
                if (matches.isEmpty()) {
                    Text(
                        if (list.isEmpty()) {
                            context.getString(
                                AppR.string.yj_importshelf5,
                            )
                        } else {
                            context.getString(AppR.string.yj_importshelf6)
                        },
                    )
                }
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(matches, key = { it.key }) { entry ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) { GlassChip(entry.value.toString()) { open(entry.key) } }
                            GlassChip(context.getString(AppR.string.yj_importshelf7)) {
                                if (!busy) selected = entry.key
                                name = entry.value.toString()
                                removing = false
                            }
                        }
                    }
                }
                selected?.let { id ->
                    GlassAlertDialog(
                        onDismissRequest = { selected = null },
                        title = {
                            Text(
                                if (removing) {
                                    context.getString(
                                        AppR.string.yj_importshelf8,
                                    )
                                } else {
                                    context.getString(AppR.string.yj_importshelf9)
                                },
                            )
                        },
                        text = {
                            if (removing) {
                                Text(context.getString(AppR.string.yj_remove, list[id]?.toString().orEmpty()))
                            } else {
                                Column {
                                    androidx.compose.material3.OutlinedTextField(
                                        name,
                                        {
                                            name = it.take(160)
                                        },
                                        singleLine = true,
                                        modifier = androidx.compose.ui.Modifier.glassInput(),
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                        colors = glassInputColors(),
                                    )
                                    GlassChip(context.getString(AppR.string.yj_importshelf10)) { removing = true }
                                }
                            }
                        },
                        dismissButton = {
                            GlassChip(context.getString(AppR.string.yj_importshelf11)) { selected = null }
                        },
                        confirmButton = {
                            GlassChip(
                                if (removing) {
                                    context.getString(
                                        AppR.string.yj_importshelf12,
                                    )
                                } else {
                                    context.getString(AppR.string.yj_importshelf13)
                                },
                            ) {
                                if (removing && !busy && id.matches(Regex("[a-f0-9]{64}"))) {
                                    selected = null
                                    busy = true
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            val file = context.filesDir.resolve("imports/$id.epub")
                                            !file.exists() || file.delete()
                                        }
                                        if (ok) {
                                            prefs.edit().remove(id).apply()
                                            recent.edit().remove(id).apply()
                                            list = prefs.all
                                        }
                                        status =
                                            if (ok) {
                                                context.getString(
                                                    AppR.string.yj_importshelf14,
                                                )
                                            } else {
                                                context.getString(AppR.string.yj_importshelf15)
                                            }
                                        busy = false
                                    }
                                } else if (!removing && name.isNotBlank()) {
                                    prefs.edit().putString(id, name.trim()).apply()
                                    list = prefs.all
                                    selected = null
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun importBook(context: Context, uri: Uri): String {
    val resolver = context.contentResolver
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: error("name")
    val ext = name.substringAfterLast('.').lowercase()
    require(ext in setOf("epub", "txt", "md", "markdown"))
    val title = name.substringBeforeLast('.').take(160)
    val dir = context.filesDir.resolve("imports").apply { mkdirs() }
    val tmp = File.createTempFile("book", ".part", dir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        val cap = (if (ext == "epub") 250 else 12) * 1024 * 1024
        checkNotNull(resolver.openInputStream(uri)).use { input ->
            tmp.outputStream().buffered().use { out ->
                val b = ByteArray(65536)
                var total = 0
                while (true) {
                    val n = input.read(b)
                    if (n == -1) break
                    total += n
                    require(total <= cap)
                    digest.update(b, 0, n)
                    out.write(b, 0, n)
                }
                require(total > 0)
            }
        }
        val key = digest.digest().joinToString("") { "%02x".format(it) }
        if (ext != "epub") {
            val bytes = tmp.readBytes()
            val text = when {
                bytes.take(
                    2,
                ) == listOf<Byte>(-1, -2) || bytes.take(2) == listOf<Byte>(-2, -1) -> String(bytes, Charsets.UTF_16)
                else -> runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
                    .getOrElse { String(bytes, charset("GB18030")) }
            }
            TextPublication.write(tmp, title, key, text)
        }
        ZipFile(tmp).use { zip ->
            require(zip.getEntry("META-INF/container.xml") != null && zip.size() <= 30000)
            require(zip.entries().asSequence().sumOf { it.size.coerceAtLeast(0) } <= 1024L * 1024 * 1024)
        }
        val file = dir.resolve("$key.epub")
        check(file.exists() || tmp.renameTo(file))
        val imports = context.getSharedPreferences("imports", 0)
        if (!imports.contains(key)) imports.edit().putString(key, title).apply()
        return key
    } finally {
        tmp.delete()
    }
}

internal object TextPublication {
    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private val heading = Regex("^(#{1,6}\\s+|第[零〇一二三四五六七八九十百千万两0-9]+[卷章节回部篇]|序言|楔子|尾声).{0,90}$")

    fun write(file: File, title: String, key: String, text: String) {
        require(text.isNotBlank() && '\u0000' !in text)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun put(path: String, content: String) {
                val bytes = content.toByteArray()
                val e = ZipEntry(path)
                if (path == "mimetype") {
                    e.method = ZipEntry.STORED
                    e.size = bytes.size.toLong()
                    e.crc = java.util.zip.CRC32().apply { update(bytes) }.value
                }
                zip.putNextEntry(e)
                zip.write(bytes)
                zip.closeEntry()
            }
            put("mimetype", "application/epub+zip")
            put(
                "META-INF/container.xml",
                """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>
                <rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>
                """.trimIndent(),
            )
            val html = "<html xmlns=\"http://www.w3.org/1999/xhtml\">"
            val toc = StringBuilder()
            val manifest = StringBuilder()
            val spine = StringBuilder()
            var i = 0
            var label = xml(title)
            val body = StringBuilder()
            fun flush() {
                if (body.isEmpty()) return
                require(++i < 10000)
                put("$i.xhtml", "$html<head><title>$label</title></head><body>$body</body></html>")
                toc.append("<li><a href=\"$i.xhtml\">$label</a></li>")
                manifest.append("<item id=\"s$i\" href=\"$i.xhtml\" media-type=\"application/xhtml+xml\"/>")
                spine.append("<itemref idref=\"s$i\"/>")
                body.clear()
            }
            text.removePrefix("\uFEFF").lineSequence().forEach { raw ->
                val line = raw.filter { it >= ' ' || it == '\t' }.trimEnd()
                if (line.isBlank()) return@forEach
                if (heading.matches(line.trim())) {
                    flush()
                    label = xml(line.trim().trimStart('#').trim())
                    body.append("<h2>$label</h2>")
                } else {
                    if (body.length > 50000) {
                        flush()
                        label = "第 ${i + 1} 节"
                    }
                    body.append("<p>${xml(line)}</p>")
                }
            }
            flush()
            require(i > 0)
            put(
                "nav.xhtml",
                """
                $html<head><title>目录</title></head><body>
                <nav xmlns:epub="http://www.idpf.org/2007/ops" epub:type="toc"><ol>$toc</ol></nav></body></html>
                """.trimIndent(),
            )
            put(
                "book.opf",
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">$key</dc:identifier>
                <dc:title>${xml(title)}</dc:title><dc:language>zh</dc:language>
                <meta property="dcterms:modified">${java.time.Instant.now().truncatedTo(
                    java.time.temporal.ChronoUnit.SECONDS,
                )}</meta>
                </metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                $manifest</manifest><spine>$spine</spine></package>
                """.trimIndent(),
            )
        }
    }
}
