@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package eu.kanade.tachiyomi.ui.reader.epub

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import eu.kanade.presentation.glass.GlassAction
import eu.kanade.presentation.glass.GlassAlertDialog
import eu.kanade.presentation.glass.GlassButton
import eu.kanade.presentation.glass.GlassChip
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.glass.glassInput
import eu.kanade.presentation.glass.glassInputColors
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positionsByReadingOrder
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.ReadError
import tachiyomi.presentation.core.glass.GlassSlider
import tachiyomi.presentation.core.glass.GlassThumb
import tachiyomi.presentation.core.glass.glassSliderColors
import java.io.File
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource as controlText
import eu.kanade.tachiyomi.R as AppR

class EpubActivity : BaseActivity() {
    private val settings by lazy { getSharedPreferences("epub-layout", MODE_PRIVATE) }
    private var book by mutableStateOf<Book?>(null)
    private var navigator: EpubNavigatorFragment? = null
    private var current by mutableStateOf<Locator?>(null)
    private var panel by mutableStateOf(0)
    private var desk by mutableStateOf<ReadingDesk?>(null)
    private var info by mutableStateOf(false)
    private var infoMask by mutableStateOf(15)
    private var speed by mutableStateOf(24f)
    private var auto by mutableStateOf(false)
    private var contentsQuery by mutableStateOf("")
    private var returnPoint by mutableStateOf<Locator?>(null)
    private var bold by mutableStateOf(false)
    private var justify by mutableStateOf(false)
    private var restored = false
    private var restoreJob: Job? = null
    private val selection = object : android.view.ActionMode.Callback {
        override fun onCreateActionMode(mode: android.view.ActionMode, menu: android.view.Menu) =
            desk?.onCreateActionMode(mode, menu) == true
        override fun onPrepareActionMode(mode: android.view.ActionMode, menu: android.view.Menu) = false
        override fun onActionItemClicked(mode: android.view.ActionMode, item: android.view.MenuItem) =
            desk?.onActionItemClicked(mode, item) == true
        override fun onDestroyActionMode(mode: android.view.ActionMode) {
            desk?.onDestroyActionMode(mode)
        }
    }
    private var failed by mutableStateOf(false)
    private var timeout by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var size by mutableStateOf(1.15f)
    private var spacing by mutableStateOf(1.65f)
    private var margin by mutableStateOf(1f)
    private var scroll by mutableStateOf(false)
    private var paper by mutableStateOf(0)
    private var paragraph by mutableStateOf(-1f)
    private var indent by mutableStateOf(-1)
    private var font by mutableStateOf(0)
    private var original by mutableStateOf(false)
    private var vertical by mutableStateOf(8f)
    private var timer = 0L
    private var saveJob: Job? = null
    private var loadJob: Job? = null
    private var seekJob: Job? = null
    private var styleJob: Job? = null
    private var warmJob: Job? = null
    private var touched = false
    private var downY = 0f
    private var downX = 0f
    private var tracking = false
    private var turnTime = 0L
    private var preciseLocation by mutableStateOf(false)
    private var start: Locator? = null
    private val frameId = View.generateViewId()
    private val library get() = appGraph.epubLibrary
    private val createdAt = SystemClock.elapsedRealtime()
    private val colors = intArrayOf(
        -1,
        0xfffaf4e8.toInt(),
        0xff121212.toInt(),
        0xfffffcf5.toInt(),
        0xffe2ebdf.toInt(),
        0xff23272a.toInt(),
        0xfff5f1e6.toInt(),
    )
    private val localFont get() = File(filesDir, "reader-font.ttf")
    private var fontData: List<String>? = null
    private var ink by mutableStateOf(0xff292823.toInt())
    private var menuWidth by mutableStateOf(40)
    private val edge get() = (100 - menuWidth) / 200f
    private val darkPaper get() = androidx.core.graphics.ColorUtils.calculateLuminance(colors[paper]) < 0.35
    private var remaining by mutableStateOf<Int?>(null)
    private var visual by mutableStateOf("")
    private val counts = mutableMapOf<String, Int>()
    private var countSignature = ""
    private var surveyJob: Job? = null
    private var measured by mutableStateOf(0)
    private var countEpoch by mutableStateOf(0)

    private var foregroundReading = false

    private fun startSurvey() {
        if (!foregroundReading) return
        val opened = book ?: return
        if (surveyJob?.isActive == true || current == null || failed || opened.progress.privateMode) return
        val urls = opened.publication.readingOrder.map { it.url().toString() }
        val epoch = layoutEpoch
        surveyJob = lifecycleScope.launch {
            delay(2300)
            val targets = urls.distinct()
            if (targets.all { it in counts }) return@launch
            val network = if (opened.downloaded) {
                null
            } else {
                getSystemService(android.net.ConnectivityManager::class.java)
                    ?: return@launch
            }
            fun idle() = !auto && !reflowing && panel != 4 && !failed && strip?.seam() == null &&
                SystemClock.uptimeMillis() - lastInput > 1500 &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

            // Recheck before every resource. Release the probe while waiting for a free network.
            val power = getSystemService(android.os.PowerManager::class.java)
            val battery = getSystemService(android.os.BatteryManager::class.java)
            fun allowed(): Boolean {
                if (power?.isPowerSaveMode == true) return false
                val memory = android.app.ActivityManager.MemoryInfo()
                getSystemService(android.app.ActivityManager::class.java)?.getMemoryInfo(memory)
                if (memory.lowMemory) return false
                if (battery != null && !battery.isCharging &&
                    battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) in 0..15
                ) {
                    return false
                }
                return network == null || (network.activeNetwork != null && !network.isActiveNetworkMetered)
            }
            while (true) {
                while (!allowed()) delay(5000)
                while (!idle()) delay(400)
                if (targets.all { it in counts }) return@launch
                var paused = false
                optional {
                    PageSurvey(
                        findViewById(frameId),
                        localFont.takeIf {
                            font == 3 && !original
                        },
                    ).run(targets, scroll, ::idle, {
                        it !in
                            counts
                    }, {
                        allowed().also { paused = !it }
                    }) { href, pages ->
                        if (layoutEpoch == epoch && href !in counts) {
                            rememberCount(opened, href, pages)
                            if (targets.all { it in counts }) countEpoch++
                        }
                    }
                }
                if (!paused) break
            }
        }
    }

    private fun rememberCount(opened: Book, href: String, total: Int) {
        val frame = findViewById<View>(frameId)
        val height = frame.height - frame.paddingTop - frame.paddingBottom
        if (height < 1 || frame.width < 1) return
        val signature = listOf(
            opened.progress.layoutRevision, frame.width, height, resources.displayMetrics.density,
            resources.configuration.fontScale, scroll, size, spacing, margin, vertical, indent, paragraph,
            font, original, bold, justify, info, paper, if (font == 3) localFont.lastModified() else 0L,
        ).joinToString("|")
        val cache = if (opened.progress.privateMode || opened.progress.layoutRevision.isEmpty()) {
            null
        } else {
            getSharedPreferences("epub-pages-${opened.progress.key}", MODE_PRIVATE)
        }
        if (signature != countSignature) {
            counts.clear()
            countSignature = signature
            if (cache != null && cache.getString("layout", null) == signature) {
                cache.all.forEach { (key, value) -> if (value is Int && value > 0) counts[key] = value }
            } else {
                cache?.edit()?.clear()?.putString("layout", signature)?.apply()
            }
        }
        if (counts.put(href, total) != total) cache?.edit()?.putInt(href, total)?.apply()
        measured = counts.size
    }

    private var preview by mutableStateOf("")
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val success = withContext(Dispatchers.IO) {
                    optional {
                        val tmp = File.createTempFile("typeface", ".tmp", filesDir)
                        try {
                            checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                                tmp.outputStream().use { output ->
                                    val buffer = ByteArray(32768)
                                    var total = 0
                                    while (true) {
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        total += n
                                        require(total <= 24 * 1024 * 1024)
                                        output.write(buffer, 0, n)
                                    }
                                }
                            }
                            checkNotNull(android.graphics.Typeface.Builder(tmp).build())
                            check(tmp.renameTo(localFont))
                            true
                        } finally {
                            tmp.delete()
                        }
                    }
                }
                if (success == true) {
                    fontData = null
                    font = 3
                    original = false
                    reflow()
                } else {
                    android.widget.Toast.makeText(this@EpubActivity, "请选择有效的 TTF 或 OTF 字体（限 24 MB）", 0).show()
                }
            }
        }
    }

    private fun trace(stage: String) {
        if (packageName.endsWith(".dev")) {
            android.util.Log.i("YueJieEpub", "$stage +${SystemClock.elapsedRealtime() - createdAt}ms")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        enableEdgeToEdge()
        super.onCreate(null)
        info = settings.getBoolean("info", false)
        infoMask = settings.getInt("infoMask", 15)
        speed = settings.getFloat("speed", 24f)
        bold = settings.getBoolean("bold", false)
        justify = settings.getBoolean("justify", false)
        size = settings.getFloat("size", size)
        spacing = settings.getFloat("spacing", spacing)
        margin = settings.getFloat("margin", margin)
        scroll = settings.getBoolean("scroll", false)
        layoutScroll = scroll
        paragraph = settings.getFloat("paragraph", -1f)
        indent = settings.getInt("indent", -1)
        font = settings.getInt("font", 0)
        original = settings.getBoolean("original", false)
        vertical = settings.getFloat("vertical", 8f)
        colors[6] = settings.getInt("customPaper", colors[6])
        ink = settings.getInt("customInk", ink)
        menuWidth = settings.getInt("menuWidth", 40).coerceIn(20, 60)
        paper =
            settings.getInt(
                "paper",
                if (resources.configuration.uiMode and 48 ==
                    32
                ) {
                    2
                } else {
                    0
                },
            ).coerceIn(0, colors.lastIndex)
        val root = FrameLayout(this)
        val frame = FragmentContainerView(this).apply { id = frameId }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val gap = (vertical * resources.displayMetrics.density).toInt()
            val safe = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.displayCutout())
            val header = if (info) (30 * resources.displayMetrics.density).toInt() else 0
            frame.setPadding(safe.left, safe.top + gap + header, safe.right, safe.bottom + gap)
            insets
        }
        root.addView(frame, -1, -1)
        root.addView(ComposeView(this).apply { setContent { TachiyomiTheme(aurora = false) { Controls() } } }, -1, -1)
        setContentView(root)
        applyPaper()
        lifecycleScope.launch {
            delay(300)
            if (current == null) loading = true
            delay(24_700)
            if (!failed && current == null) {
                timeout = true
                failed = true
                loadJob?.cancel()
            }
        }
        loadJob = lifecycleScope.launch {
            val opened = optional {
                intent.getStringExtra("localBook")?.let { library.openImported(it) }
                    ?: try {
                        library.open(intent.getLongExtra("manga", -1), intent.getLongExtra("chapter", -1), ::trace)
                    } catch (e: java.io.IOException) {
                        offlineError =
                            getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork == null
                        timeout = e is java.net.SocketTimeoutException
                        null
                    }
            }
            if (opened == null || failed) {
                opened?.publication?.close()
                failed = true
                return@launch
            }
            book = opened
            val initial = withContext(Dispatchers.IO) {
                val saved = savedInstanceState?.getString("position")?.let { text ->
                    optional { Locator.fromJSON(JSONObject(text))?.forBook(opened.publication) }
                }
                val requested = intent.getStringExtra("tocHref")?.let { href ->
                    optional {
                        val link = opened.outline.first.first { it.url().toString() == href }
                        opened.publication.locatorFromLink(link)
                    }
                }
                if (requested != null) touched = true
                saved ?: requested ?: opened.progress.local()?.forBook(opened.publication)
            }
            start = initial
            lifecycle.withResumed {
                try {
                    if (!failed) attach(opened, initial)
                } catch (_: Exception) {
                    failed = true
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (book?.progress?.privateMode ==
            false
        ) {
            current?.let { outState.putString("position", it.toJSON().toString()) }
        }
    }

    private fun preferences() = EpubPreferences(
        fontSize = size.toDouble().takeUnless { original },
        lineHeight = spacing.toDouble().takeUnless { original },
        pageMargins = margin.toDouble(),
        paragraphSpacing = paragraph.toDouble().takeIf { !original && it >= 0 },
        paragraphIndent = indent.toDouble().takeIf { !original && it >= 0 },
        fontFamily = when {
            original -> null
            font == 1 -> FontFamily.SERIF
            font == 2 -> FontFamily.SANS_SERIF
            else -> null
        },
        publisherStyles = original,
        scroll = scroll,
        backgroundColor = Color(colors[paper]),
        textColor = if (paper == 6) Color(ink) else null,
        theme = when {
            darkPaper -> Theme.DARK
            paper == 1 -> Theme.SEPIA
            else -> Theme.LIGHT
        },
    )

    private fun applyPaper() {
        window.decorView.setBackgroundColor(colors[paper])
        findViewById<View>(frameId)?.setBackgroundColor(colors[paper])
        updateSystemBars()
    }

    private fun updateSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !darkPaper
        controller.isAppearanceLightNavigationBars = !darkPaper
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val bars = WindowInsetsCompat.Type.systemBars()
        if (panel == 0 && !failed) controller.hide(bars) else controller.show(bars)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isFinishing) updateSystemBars()
    }

    private val pagedPace = ReadingPace()
    private val scrollPace = ReadingPace()

    private var activeSection by mutableStateOf<String?>(null)
    private var sectionJob: Job? = null
    private var sections = emptyMap<String, List<Link>>()
    private var requestedSection: String? = null

    private fun refreshSection(path: String) {
        sectionJob?.cancel()
        val links = sections[resourceKey(path)].orEmpty()
        if (links.isEmpty()) return
        sectionJob = lifecycleScope.launch {
            delay(350)
            val opened = book ?: return@launch
            fun valid() = !failed && !reflowing && current?.href?.toString() == path &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!valid()) return@launch
            val preferred = requestedSection ?: activeSection ?: opened.progress.lastSection()
            val match = if (links.size == 1) {
                0
            } else {
                val ids = org.json.JSONArray(links.map { it.url().toString().substringAfter('#', "") })
                val target = links.indexOfFirst { it.url().toString() == preferred }
                val script = """
                    (()=>{let found=-1,selected=-1;
                      $ids.forEach((a,i)=>{
                        if(!a){if(found<0)found=i;return}
                        let id;try{id=decodeURIComponent(a)}catch(e){id=a}
                        const el=document.getElementById(id)||document.getElementsByName(id)[0];
                        if(!el||!el.getClientRects().length)return;
                        const r=el.getBoundingClientRect();
                        const visible=r.left>=0 && r.left<innerWidth && r.top>=0 && r.top<innerHeight;
                        if(i===$target && visible)selected=i;
                        if(r.left<0 || (r.left<innerWidth*.5 && r.top<=innerHeight*.4))found=i;
                      });return selected>=0?selected:found})()
                """.trimIndent()
                optional { navigator?.evaluateJavascript(script)?.toIntOrNull() } ?: -1
            }
            if (!valid()) return@launch
            val href = links.getOrNull(match)?.url()?.toString() ?: return@launch
            requestedSection = null
            activeSection = href
            delay(650)
            if (valid() && activeSection == href) opened.progress.recordSection(href)
        }
    }

    private fun trackPace(href: String, page: Int? = null) {
        val pace = if (scroll) scrollPace else pagedPace
        if (timer == 0L || auto || panel != 0 || reflowing || failed || seekJob?.isActive == true ||
            book?.progress?.privateMode != false
        ) {
            pace.pause()
            return
        }
        val position = if (scroll) strip?.visibleScreen() else page?.toDouble()
        if (position != null) pace.observe("$layoutEpoch:$href", position, SystemClock.elapsedRealtime())
    }

    private fun stylePage() {
        styleJob?.cancel()
        styleJob = lifecycleScope.launch {
            val nav = navigator ?: return@launch
            val custom = if (!original && font == 3) {
                fontData ?: withContext(Dispatchers.IO) {
                    optional {
                        // Encode in multiples of three to avoid a second full-size source byte array.
                        localFont.inputStream().use { input ->
                            val bytes = ByteArray(96 * 1024)
                            val data = mutableListOf<String>()
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val count = input.read(bytes)
                                if (count < 0) break
                                var used = count
                                while (used % 3 != 0) {
                                    val next = input.read()
                                    if (next < 0) break
                                    bytes[used++] = next.toByte()
                                }
                                val flags = android.util.Base64.NO_WRAP
                                data.add(android.util.Base64.encodeToString(bytes, 0, used, flags))
                            }
                            data
                        }
                    }
                }?.also { fontData = it.takeIf { parts -> parts.size <= 32 } }
            } else {
                fontData = null
                null
            }
            val css = if (original) {
                ""
            } else {
                buildString {
                    append("p{line-break:strict;overflow-wrap:break-word;")
                    if (justify) append("text-align:justify!important;text-justify:inter-character;")
                    if (bold) append("font-weight:600!important;")
                    if (paper == 5) append("color:#b9bdbf!important;")
                    append("}p.yj-spaced{text-indent:0!important}")
                }
            }
            optional {
                nav.evaluateJavascript(
                    """
                    (()=>{
                      let s=document.getElementById('yj-reader-style');
                      if(!s){s=document.createElement('style');s.id='yj-reader-style';document.head.appendChild(s)}
                      s.textContent=${JSONObject.quote(css)};
                      document.querySelectorAll('p').forEach(p=>p.classList.toggle('yj-spaced',
                        ${!original && indent == 2} && /^[\u3000\u00a0]{2}/.test(p.textContent)));
                      if(${custom == null})document.getElementById('yj-reader-font')?.remove();
                    })()
                    """.trimIndent(),
                )
                if (custom != null) {
                    val key = localFont.lastModified().toString()
                    val ready = nav.evaluateJavascript(
                        "document.getElementById('yj-reader-font')?.dataset.key==='$key'",
                    )
                    if (ready != "true") {
                        nav.evaluateJavascript("window.yjFontBuffer=''")
                        for (chunk in custom) {
                            nav.evaluateJavascript("void(window.yjFontBuffer+='$chunk')")
                        }
                        nav.evaluateJavascript(
                            """
                            (()=>{
                              document.getElementById('yj-reader-font')?.remove();
                              const s=document.createElement('style');s.id='yj-reader-font';s.dataset.key='$key';
                              s.textContent='@font-face{font-family:YJLocal;src:url(data:font/ttf;base64,'+
                                window.yjFontBuffer+')} body,body p,body span{font-family:YJLocal!important}';
                              delete window.yjFontBuffer;document.head.appendChild(s);
                            })()
                            """.trimIndent(),
                        )
                    }
                }
            }
        }
    }

    private var reflowJob: Job? = null
    private var layoutScroll = false
    private var savedAnchor: String? = null
    private var anchorHref: String? = null
    private var layoutEpoch by mutableStateOf(0)
    private var lastInput = 0L
    private var ignoreTap = false
    private var reflowing = false
    private var offlineError by mutableStateOf(false)

    private fun clearAnchor() {
        savedAnchor = null
        anchorHref = null
        if (reflowing) {
            reflowJob?.cancel()
            reflowing = false
        }
    }

    private fun sectionLabel() = getString(if (scroll) AppR.string.yj_screens else AppR.string.yj_section)

    private fun reflow(headerOnly: Boolean = false) {
        val seam = strip?.seam()
        val position = current
        val previousScroll = layoutScroll
        val href = position?.href?.toString()
        reflowJob?.cancel()
        val epoch = ++layoutEpoch
        reflowing = true
        reflowJob = lifecycleScope.launch {
            try {
                val nav = navigator ?: return@launch
                val anchor = if (seam == null && href != null) {
                    // Repagination changes the first visible line. Recapturing it on each toggle
                    // walks backwards through the book. Real navigation calls clearAnchor().
                    savedAnchor?.takeIf { anchorHref == href && (!headerOnly || !scroll) } ?: optional {
                        nav.evaluateJavascript(ReadingAnchor.capture)?.takeIf { it.startsWith("[") }
                    }
                } else {
                    null
                }
                savedAnchor = anchor
                anchorHref = href
                strip?.reset()
                layoutScroll = scroll
                if (headerOnly) window.decorView.requestApplyInsets() else applyLayout()
                if (anchor != null) {
                    for (wait in listOf(100L, 180L, 300L, 420L)) {
                        delay(wait)
                        if (href != current?.href?.toString() || epoch != layoutEpoch) break
                        optional { nav.evaluateJavascript(ReadingAnchor.restore(anchor, scroll)) }
                    }
                    if (font == 3) {
                        styleJob?.join()
                        delay(150)
                        if (href ==
                            current?.href?.toString()
                        ) {
                            optional { nav.evaluateJavascript(ReadingAnchor.restore(anchor, scroll)) }
                        }
                    }
                } else if (seam != null && previousScroll && scroll) {
                    delay(300)
                    val i =
                        book?.publication?.readingOrder?.indexOfFirst { it.url() == position?.href } ?: return@launch
                    strip?.restoreSeam(i, seam.first, seam.second)
                }
            } finally {
                if (layoutEpoch == epoch) {
                    reflowing = false
                    current?.href?.toString()?.let(::refreshSection)
                }
            }
        }
    }

    private fun applyLayout() {
        settings.edit().putBoolean("bold", bold).putBoolean("justify", justify)
            .putFloat("size", size).putFloat("spacing", spacing).putFloat("margin", margin)
            .putInt("paper", paper).putBoolean("scroll", scroll).putInt("font", font)
            .putFloat("vertical", vertical).putInt("indent", indent).putFloat("paragraph", paragraph)
            .putBoolean("original", original).apply()
        visual = ""
        counts.clear()
        countSignature = ""
        measured = 0
        surveyJob?.cancel()
        surveyJob = null
        startSurvey()
        applyPaper()
        window.decorView.requestApplyInsets()
        navigator?.submitPreferences(preferences())
        stylePage()
    }

    private fun attach(opened: Book, initial: Locator?) {
        val order = opened.publication.readingOrder
        val factory = EpubNavigatorFactory(opened.publication).createFragmentFactory(
            configuration = EpubNavigatorFragment.Configuration(
                shouldApplyInsetsPadding = false,
                selectionActionModeCallback = selection,
            ),
            initialLocator = initial,
            initialPreferences = preferences(),
            paginationListener = object : EpubNavigatorFragment.PaginationListener {
                override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
                    if (scroll || totalPages < 1) return
                    val page = (pageIndex + 1).coerceIn(1, totalPages)
                    val href = locator.href.toString()
                    trackPace(href, page)
                    remaining = totalPages - page
                    rememberCount(opened, href, totalPages)
                    visual = if (order.all { it.url().toString() in counts }) {
                        val offset = order.takeWhile {
                            it.url().toString() != href
                        }.sumOf { counts.getValue(it.url().toString()) }
                        getString(AppR.string.yj_whole) +
                            " ${offset + page}/${order.sumOf { counts.getValue(it.url().toString()) }}"
                    } else {
                        "${sectionLabel()} $page/$totalPages"
                    }
                }
                override fun onPageLoaded() {
                    stylePage()
                }
            },
            listener = object : EpubNavigatorFragment.Listener {
                override fun onExternalLinkActivated(url: AbsoluteUrl) = Unit
                override fun onResourceLoadFailed(href: Url, error: ReadError) {
                    runOnUiThread {
                        val active = current?.href ?: initial?.href ?: order.first().url()
                        if (resourceKey(active.toString()) == resourceKey(href.toString())) failed = true
                    }
                }
            },
        )
        val nav = factory.instantiate(classLoader, EpubNavigatorFragment::class.java.name) as EpubNavigatorFragment
        navigator = nav
        supportFragmentManager.beginTransaction().replace(frameId, nav).commitNow()
        desk = ReadingDesk(this, opened, nav, lifecycleScope) { panel = 4 }
        nav.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                if (ignoreTap || desk?.selecting == true) return true
                val x = event.point.x / nav.publicationView.width.coerceAtLeast(1)
                if (panel == 0 && x !in edge..(1f - edge)) {
                    if (scroll) return true
                    clearAnchor()
                }
                when {
                    panel != 0 -> panel = 0
                    x in edge..(1f - edge) -> panel = 1
                    SystemClock.uptimeMillis() - turnTime >= 180 -> {
                        turnTime = SystemClock.uptimeMillis()
                        touched = true
                        if (x < edge) nav.goBackward() else nav.goForward()
                    }
                }
                return true
            }
        })
        sections = opened.outline.first.groupBy { resourceKey(it.url().toString()) }
        if (!opened.progress.privateMode) {
            val key = opened.progress.key
            pagedPace.previous = settings.getLong("$key.paged", 0)
            scrollPace.previous = settings.getLong("$key.scroll", 0)
        }
        var localIndex = emptyList<List<Locator>>()
        if (opened.onlinePositions == null) {
            lifecycleScope.launch {
                localIndex = withContext(Dispatchers.IO) {
                    optional { opened.publication.positionsByReadingOrder() }.orEmpty()
                }
                opened.progress.rememberWeight(localIndex.sumOf { it.size })
                current = current?.let { alignPosition(order, localIndex, it) }
            }
        }
        opened.onlinePositions?.let { positions ->
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { optional { positions.refresh() } }
                if (positions.ready) {
                    opened.progress.rememberWeight(positions.count)
                    current = current?.let { positions.align(it) }
                    preciseLocation = true
                }
            }
        }
        timer = SystemClock.elapsedRealtime()
        lifecycleScope.launch {
            optional {
                opened.progress.restore(opened.publication) {
                    !failed && !touched && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }?.let { remote ->
                    if (nav.go(remote)) start = remote
                }
            }
            if (opened.progress.privateMode || opened.id < 0) return@launch
            val connectivity = getSystemService(android.net.ConnectivityManager::class.java) ?: return@launch
            val wake = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            val callback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    wake.trySend(Unit)
                }
            }
            val registered = runCatching { connectivity.registerDefaultNetworkCallback(callback) }.isSuccess
            val unsubscribe = opened.progress.observePending { wake.trySend(Unit) }
            try {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (book === opened && !failed) {
                        if (!opened.progress.hasPending()) {
                            wake.receive()
                            continue
                        }
                        if (registered && connectivity.activeNetwork == null) {
                            wake.receive()
                        } else {
                            kotlinx.coroutines.withTimeoutOrNull(15000L) { wake.receive() }
                        }
                        if (book !== opened || failed ||
                            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                        ) {
                            continue
                        }
                        if (connectivity.activeNetwork !=
                            null
                        ) {
                            optional { opened.progress.retryPending(opened.publication) }
                        }
                    }
                }
            } finally {
                if (registered) runCatching { connectivity.unregisterNetworkCallback(callback) }
                unsubscribe()
                wake.close()
            }
        }
        lifecycleScope.launch {
            nav.currentLocator.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED).collect { loc ->
                if (!foregroundReading) return@collect
                val changed = current?.href != loc.href
                if (scroll) trackPace(loc.href.toString())
                if (changed) activeSection = null
                refreshSection(loc.href.toString())
                preciseLocation = opened.onlinePositions?.ready != false
                current = opened.onlinePositions?.align(loc) ?: alignPosition(order, localIndex, loc)
                if (!restored && !touched && scroll && loc.href == initial?.href) {
                    restored = true
                    opened.progress.seam()?.let { (index, ratio) ->
                        val owner = order.indexOfFirst { it.url() == loc.href }
                        if (owner == index || owner == index + 1) {
                            restoreJob = lifecycleScope.launch {
                                val controller =
                                    strip
                                        ?: ChapterStrip(findViewById(frameId)) {
                                            motion.set(this@EpubActivity, it)
                                        }.also {
                                            strip =
                                                it
                                        }
                                repeat(20) {
                                    delay(100)
                                    if (touched || failed || current?.href != loc.href ||
                                        opened.progress.seam() == null
                                    ) {
                                        return@launch
                                    }
                                    if (controller.restoreSeam(owner, index, ratio)) return@launch
                                }
                            }
                        }
                    }
                }
                if (changed) {
                    if (surveyJob == null) startSurvey()
                    stylePage()
                    warmJob?.cancel()
                    if (foregroundReading && !opened.downloaded && !opened.progress.privateMode) {
                        warmJob = launch(Dispatchers.IO) {
                            delay(1800)
                            val index = order.indexOfFirst { it.url() == loc.href }
                            val network = getSystemService(android.net.ConnectivityManager::class.java)
                            if (index >= 0 && network?.isActiveNetworkMetered == false &&
                                network.activeNetwork != null
                            ) {
                                order.getOrNull(index + 1)?.let { opened.warm(it.url()) }
                            }
                        }
                    }
                }
                if (start == null) start = loc
                saveJob?.cancel()
                if (touched) {
                    saveJob = launch {
                        delay(750)
                        save()
                    }
                }
            }
        }
    }

    private var strip: ChapterStrip? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        motion.input()
        lastInput = SystemClock.uptimeMillis()
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            ignoreTap = auto || desk?.selecting == true
            auto = false
            restoreJob?.cancel()
            downX = event.x
            downY = event.y
        } else if (event.actionMasked == MotionEvent.ACTION_CANCEL || event.pointerCount > 1 ||
            kotlin.math.hypot(event.x - downX, event.y - downY) >
            android.view.ViewConfiguration.get(this).scaledTouchSlop
        ) {
            ignoreTap = true
            if (panel == 0) clearAnchor()
        }
        if (scroll && panel == 0 && !failed && navigator != null && current != null && desk?.selecting != true) {
            val controller =
                strip ?: ChapterStrip(findViewById(frameId)) { motion.set(this@EpubActivity, it) }.also { strip = it }
            if (controller.touch(event) { super.dispatchTouchEvent(it) }) {
                tracking = false
                touched = true
                return true
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = (navigator != null) && panel == 0 && !failed
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (tracking && event.pointerCount == 1) {
                val distance = kotlin.math.hypot(event.x - downX, event.y - downY)
                if (distance > android.view.ViewConfiguration.get(this).scaledTouchSlop) touched = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> tracking = false
        }
        return super.dispatchTouchEvent(event)
    }

    private fun save() {
        val loc = current ?: return
        if (!touched || failed) return
        book?.progress?.saveSeam(strip?.seam())
        if (loc == start) return
        book?.progress?.save(loc)
        start = loc
    }

    override fun onPause() {
        foregroundReading = false
        sectionJob?.cancel()
        book?.progress?.takeUnless { it.privateMode }?.let { progress ->
            val editor = settings.edit()
            pagedPace.median?.let { editor.putLong("${progress.key}.paged", it) }
            scrollPace.median?.let { editor.putLong("${progress.key}.scroll", it) }
            editor.apply()
        }
        pagedPace.pause()
        scrollPace.pause()
        auto = false
        surveyJob?.cancel()
        surveyJob = null
        strip?.pauseMotion()
        warmJob?.cancel()
        saveJob?.cancel()
        save()
        val duration = if (timer > 0) SystemClock.elapsedRealtime() - timer else 0L
        timer = 0L
        if (!failed && current != null) desk?.record(duration)
        book?.let {
            if (!failed && current != null) {
                library.record(
                    it,
                    duration,
                    touched && preciseLocation && (current?.locations?.totalProgression ?: 0.0) >= 0.98,
                )
            }
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        foregroundReading = true
        if (navigator != null) {
            timer = SystemClock.elapsedRealtime()
            current?.href?.toString()?.let(::refreshSection)
        }
        startSurvey()
    }

    override fun onDestroy() {
        super.onDestroy()
        book?.publication?.close()
    }

    @Composable
    private fun Controls() {
        BackHandler(panel != 0) { panel = if (panel > 1) 1 else 0 }
        val opened = book
        LaunchedEffect(panel != 0 || failed) {
            pagedPace.pause()
            scrollPace.pause()
            updateSystemBars()
        }
        LaunchedEffect(auto, panel, failed) {
            if (!auto || panel != 0 || failed || !scroll) return@LaunchedEffect
            val controller =
                strip ?: ChapterStrip(findViewById(frameId)) { motion.set(this@EpubActivity, it) }.also { strip = it }
            controller.pauseMotion()
            var last = androidx.compose.runtime.withFrameNanos { it }
            var fraction = 0f
            val minutes = desk?.stopMinutes ?: 0
            val deadline = SystemClock.elapsedRealtime() + minutes * 60000L
            while (auto && panel == 0 && !failed) {
                if (minutes > 0 && SystemClock.elapsedRealtime() >= deadline) {
                    auto = false
                    break
                }
                val now = androidx.compose.runtime.withFrameNanos { it }
                fraction += (now - last).coerceIn(0, 50000000) / 1e9f * speed * resources.displayMetrics.density
                last = now
                if (fraction >= 1) {
                    touched = true
                    if (!controller.advance(fraction.toInt())) auto = false
                    fraction -= fraction.toInt()
                }
            }
        }
        androidx.compose.runtime.DisposableEffect(auto) {
            val frame = findViewById<View>(frameId)
            frame.keepScreenOn = auto
            onDispose { frame.keepScreenOn = false }
        }
        val visible = panel != 0 && !failed && current != null
        val opacity by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(if (visible) 180 else 150),
            label = "Reader controls",
        )
        val fading by remember { androidx.compose.runtime.derivedStateOf { opacity > 0f } }
        if (panel != 0 || failed || fading) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { panel = 0 })
        }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
            if (info && panel == 0 && !failed && opened != null && current != null) {
                var clock by remember { mutableStateOf("") }
                LaunchedEffect(infoMask) {
                    if (infoMask and 6 == 0) {
                        clock = ""
                        return@LaunchedEffect
                    }
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        while (true) {
                            val battery = if (infoMask and 4 ==
                                0
                            ) {
                                null
                            } else {
                                getSystemService(android.os.BatteryManager::class.java)
                                    ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                            }
                            clock = buildList {
                                if (infoMask and 2 !=
                                    0
                                ) {
                                    add(
                                        android.text.format.DateFormat.getTimeFormat(
                                            this@EpubActivity,
                                        ).format(java.util.Date()),
                                    )
                                }
                                if (infoMask and 4 != 0 && battery != null && battery in 0..100) add("$battery%")
                            }.joinToString(" · ")
                            delay(60000L - System.currentTimeMillis() % 60000L)
                        }
                    }
                }
                val title = remember(current?.href, activeSection) {
                    opened.outline.first.firstOrNull {
                        if (activeSection != null) {
                            it.url().toString() == activeSection
                        } else {
                            resourceKey(it.url().toString()) == resourceKey(current?.href.toString())
                        }
                    }?.title ?: current?.title ?: opened.title
                }
                val percent = ((current?.locations?.totalProgression ?: 0.0) * 1000).toInt() / 10.0
                Text(
                    buildList {
                        if (infoMask and 1 != 0) add(title.take(15))
                        if (infoMask and 8 != 0) add("$percent%")
                        if (clock.isNotBlank()) add(clock)
                    }.joinToString("  ·  "),
                    Modifier.align(Alignment.TopCenter),
                    color = androidx.compose.ui.graphics.Color(
                        if (darkPaper) {
                            0xffb3b3b3
                        } else {
                            0xff626266
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
            if (failed || current == null) {
                if (!failed && !loading) return@Box
                GlassSurface(Modifier.align(Alignment.Center), fill = MaterialTheme.colorScheme.surfaceVariant) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (failed) {
                            Text(
                                if (offlineError) {
                                    "网络未连接"
                                } else if (timeout) {
                                    "打开电子书超时"
                                } else {
                                    "无法打开这本书"
                                },
                            )
                            Text(
                                if (offlineError) {
                                    "请联网后重试，或打开已下载的书。"
                                } else if (opened !=
                                    null
                                ) {
                                    "正文未能正常加载，请重试。"
                                } else {
                                    "请检查 Komga 连接、阅读权限或离线文件。"
                                },
                            )
                            GlassButton("重试") { if (!isFinishing && !isDestroyed) recreate() }
                        } else {
                            CircularProgressIndicator()
                            Text("正在打开电子书…")
                        }
                        GlassChip(controlText(AppR.string.yj_back)) { finish() }
                    }
                }
            } else if (opened != null && panel != 2 && (visible || fading)) {
                val tint = lerp(
                    MaterialTheme.colorScheme.surface,
                    androidx.compose.ui.graphics.Color(colors[paper]),
                    0.1f,
                )
                    .copy(alpha = 0.92f)
                val top = Modifier.fillMaxWidth().align(Alignment.TopCenter).graphicsLayer {
                    alpha = opacity
                    translationY = (opacity - 1f) * 6.dp.toPx()
                }
                GlassSurface(top, fill = tint) {
                    Row(
                        Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassChip(controlText(AppR.string.yj_back)) { finish() }
                        Text(
                            opened.title,
                            Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        GlassChip(controlText(AppR.string.yj_tools), selected = panel == 4) {
                            panel =
                                if (panel == 4) 1 else 4
                        }
                        GlassChip(controlText(AppR.string.yj_close)) { panel = 0 }
                    }
                }
                val bottom = Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer {
                    alpha = opacity
                    translationY = (1f - opacity) * 6.dp.toPx()
                }
                GlassSurface(bottom, fill = tint) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.fillMaxWidth().animateContentSize(tween(200), alignment = Alignment.BottomCenter),
                        ) {
                            if (panel == 3) LayoutControls()
                            if (panel == 4) {
                                current?.let { loc ->
                                    val links = sections[resourceKey(loc.href.toString())].orEmpty()
                                    val section = links.firstOrNull { it.url().toString() == activeSection }
                                    desk?.Panel(
                                        loc,
                                        (section ?: links.singleOrNull())?.title,
                                        if (timer > 0) SystemClock.elapsedRealtime() - timer else 0L,
                                        info,
                                        infoMask,
                                        { mask ->
                                            infoMask = mask
                                            settings.edit().putInt("infoMask", mask).apply()
                                        },
                                        {
                                            info = !info
                                            settings.edit().putBoolean("info", info).apply()
                                            reflow(headerOnly = !reflowing)
                                        },
                                        speed,
                                        { speed = it },
                                        scroll,
                                        {
                                            settings.edit().putFloat("speed", speed).apply()
                                            panel = 0
                                            clearAnchor()
                                            auto = true
                                        },
                                    ) { target ->
                                        clearAnchor()
                                        strip?.reset()
                                        touched = true
                                        val origin = current
                                        if (navigator?.go(target) == true) returnPoint = origin
                                        panel = 0
                                    }
                                }
                            }
                        }
                        Progress(opened)
                        Options {
                            GlassChip(controlText(AppR.string.yj_toc)) { panel = 2 }
                            returnPoint?.let { origin ->
                                GlassChip(controlText(AppR.string.yj_return)) {
                                    seekJob?.cancel()
                                    clearAnchor()
                                    strip?.reset()
                                    if (navigator?.go(origin) == true) {
                                        returnPoint = null
                                        touched = true
                                        panel = 0
                                    }
                                }
                            }
                            GlassChip(controlText(AppR.string.yj_layout), selected = panel == 3) {
                                panel =
                                    if (panel == 3) 1 else 3
                            }
                            GlassChip(controlText(AppR.string.yj_pages), selected = !scroll) {
                                scroll = false
                                reflow()
                            }
                            GlassChip(controlText(AppR.string.yj_scroll), selected = scroll) {
                                scroll = true
                                reflow()
                            }
                        }
                    }
                }
            }
        }
        if (opened != null && !failed && current != null) {
            androidx.compose.animation.AnimatedVisibility(
                visible = panel == 2,
                enter = androidx.compose.animation.slideInHorizontally(tween(210)) { -it },
                exit = androidx.compose.animation.slideOutHorizontally(tween(170)) { -it },
            ) {
                GlassSurface(
                    Modifier.fillMaxHeight().fillMaxWidth(0.40f),
                    fill = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                ) {
                    Column(
                        Modifier.fillMaxSize().windowInsetsPadding(
                            WindowInsets.safeDrawing,
                        ).padding(horizontal = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                controlText(AppR.string.yj_toc),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val close = controlText(AppR.string.yj_close)
                            androidx.compose.material3.IconButton(
                                onClick = {
                                    panel = 0
                                },
                                modifier = Modifier.semantics {
                                    contentDescription =
                                        close
                                },
                            ) { Text("×", fontSize = 20.sp) }
                        }
                        Contents(opened)
                    }
                }
            }
        }
    }

    @Composable
    private fun Progress(opened: Book) {
        // Recheck the visible web view after layout: Readium can omit its first pagination callback.
        LaunchedEffect(current, panel, layoutEpoch, countEpoch) {
            if (panel == 0) return@LaunchedEffect
            remaining = null
            visual = ""
            val loc = current ?: return@LaunchedEffect
            val order = opened.publication.readingOrder
            val idx = order.indexOfFirst { it.url() == loc.href }
            if (idx < 0) return@LaunchedEffect
            val script = """
                (()=>{
                  const d=document.documentElement,b=document.body,w=d.clientWidth;
                  if(!b||w<1||document.readyState!=='complete'||document.fonts?.status==='loading')return '';
                  if($scroll && innerHeight>0){
                    const h=Math.max(d.scrollHeight,b.scrollHeight),n=Math.ceil(h/innerHeight);
                    const last=scrollY+innerHeight>=h-1;
                    return (last?n:1+Math.floor(Math.max(0,scrollY)/innerHeight))+':'+n;
                  }
                  const extent=Math.max(d.scrollWidth,b.scrollWidth);
                  if(extent<w||extent<=w+1&&Math.max(d.scrollHeight,b.scrollHeight)>d.clientHeight+4)return '';
                  const n=Math.max(1,Math.round(extent/w));
                  if(Math.abs(extent/w-n)>0.08)return '';
                  const page=Math.round(Math.abs(window.scrollX)/w)+1;
                  return page+':'+n;
                })()
            """.trimIndent()
            for (wait in listOf(100L, 350L, 650L)) {
                delay(wait)
                val raw = optional { navigator?.evaluateJavascript(script) } ?: continue
                val pair = raw.trim('"').split(':')
                val number = pair.firstOrNull()?.toIntOrNull() ?: continue
                val total = pair.getOrNull(1)?.toIntOrNull() ?: continue
                if (number !in 1..total || current != loc) continue
                val href = loc.href.toString()
                remaining = total - number
                rememberCount(opened, href, total)
                visual = if (order.all { it.url().toString() in counts }) {
                    val offset = order.take(idx).sumOf { counts.getValue(it.url().toString()) }
                    val sum = order.sumOf { counts.getValue(it.url().toString()) }
                    "${getString(AppR.string.yj_whole)} ${offset + number}/$sum"
                } else {
                    "${sectionLabel()} $number/$total"
                }
                break
            }
        }
        val status by opened.progress.status.collectAsState()
        val conflict by opened.progress.conflict.collectAsState()
        conflict?.let { remote ->
            val percent = remote.locations.totalProgression?.let { " ${(it * 1000).roundToInt() / 10.0}%" }.orEmpty()
            Options {
                GlassChip(controlText(AppR.string.yj_local)) { current?.let { opened.progress.chooseLocal(it) } }
                GlassChip("使用云端$percent") {
                    opened.progress.chooseRemote {
                        restoreJob?.cancel()
                        clearAnchor()
                        strip?.reset()
                        navigator?.go(it) == true
                    }
                }
            }
        }
        val progress = current?.locations?.totalProgression?.toFloat()?.coerceIn(0f, 1f) ?: 0f
        var target by remember { mutableStateOf<Float?>(null) }
        val value = target ?: progress
        LaunchedEffect(target) {
            preview = ""
            if (target != null) {
                delay(70)
                val loc = optional { opened.publication.locateProgression(value.toDouble()) }
                preview =
                    loc?.title ?: opened.publication.readingOrder.firstOrNull { it.url() == loc?.href }?.title.orEmpty()
            }
        }
        val label = if (target != null) {
            preview
        } else {
            listOfNotNull(
                visual.takeIf { it.isNotBlank() },

                getString(AppR.string.yj_counted, measured, opened.publication.readingOrder.size).takeIf {
                    measured in 2 until opened.publication.readingOrder.size && !opened.progress.privateMode
                },
            ).joinToString(" · ")
        }
        Text(
            (if (preciseLocation) "" else "≈ ") + "${(value * 1000).roundToInt() / 10.0}%  ·  $label",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (target == null) {
            Text(
                listOfNotNull(
                    controlText(AppR.string.yj_downloaded).takeIf {
                        opened.downloaded
                    },
                    status,
                ).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            remaining?.let { left ->
                val unit = getString(if (scroll) AppR.string.yj_screen else AppR.string.yj_page)
                val pace = if (scroll) scrollPace else pagedPace
                val basis = when {
                    pace.median != null -> AppR.string.yj_session
                    pace.previous?.let { it in 3300L..120000L } == true -> AppR.string.yj_history
                    else -> AppR.string.yj_base
                }
                val time = if (left > 0) getString(AppR.string.yj_time, pace.minutes(left), getString(basis)) else null
                Text(
                    listOfNotNull(getString(AppR.string.yj_left, left, unit), time).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        GlassSlider(
            value = value,
            onValueChange = { target = it },
            onValueChangeFinished = {
                val selected = target
                target = null
                if (selected != null) {
                    touched = true
                    seekJob?.cancel()
                    seekJob = lifecycleScope.launch {
                        optional { opened.publication.locateProgression(selected.toDouble()) }?.let {
                            clearAnchor()
                            strip?.reset()
                            val origin = current
                            if (navigator?.go(it) == true) returnPoint = origin
                        }
                    }
                }
            },
        )
    }

    @Composable
    private fun Contents(opened: Book) {
        val entries = remember(opened) {
            opened.outline.first
        }
        val urls = remember(entries) { entries.map { it.url().toString() } }
        val byResource = remember(urls) { urls.indices.groupBy { resourceKey(urls[it]) } }
        val matches = byResource[resourceKey(current?.href.toString())].orEmpty()
        val active = matches.firstOrNull { urls[it] == activeSection }
            ?: matches.singleOrNull() ?: -1
        val visited = remember(opened) { opened.progress.visited() }
        val query = contentsQuery
        val search = controlText(AppR.string.yj_search)
        val clear = controlText(AppR.string.yj_clear)
        Row(
            Modifier.fillMaxWidth().heightIn(
                min = 48.dp,
            ).background(
                MaterialTheme.colorScheme.surfaceVariant,
                androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.text.BasicTextField(
                query,
                { contentsQuery = it },
                Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = search },
                singleLine = true,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                decorationBox = { field ->
                    Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                search,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        field()
                    }
                },
            )
            if (query.isNotEmpty()) {
                androidx.compose.material3.IconButton(
                    onClick = {
                        contentsQuery = ""
                    },
                    modifier = Modifier.size(48.dp).semantics {
                        contentDescription =
                            clear
                    },
                ) { Text("×", fontSize = 18.sp) }
            }
        }
        val sectionFormat = controlText(AppR.string.yj_section_number)
        val titles = remember(entries, sectionFormat) {
            entries.mapIndexed { index, link ->
                link.title?.takeIf { it.isNotBlank() }
                    ?: sectionFormat.format(index + 1)
            }
        }
        val levels = opened.outline.second
        val folded = remember(opened) { mutableStateOf(emptySet<Int>()) }
        val filtered = remember(query, titles, entries, folded.value) {
            val term = query.trim()
            val indices = if (term.isEmpty()) {
                visibleSections(levels, folded.value)
            } else {
                titles.indices.filter { titles[it].contains(term, true) }
            }
            indices.map { IndexedValue(it, entries[it]) }
        }
        val browsing = rememberLazyListState((active - 2).coerceAtLeast(0))
        val results = rememberLazyListState()
        val state = if (query.isBlank()) browsing else results
        eu.kanade.tachiyomi.ui.base.activity.MotionHint(state.isScrollInProgress)
        LaunchedEffect(active, query.isBlank()) {
            if (query.isBlank() && active >= 0) {
                val row = filtered.indexOfFirst { it.index == active }
                if (row < 0) {
                    folded.value = emptySet()
                    browsing.scrollToItem((active - 2).coerceAtLeast(0))
                } else if (browsing.layoutInfo.visibleItemsInfo.none { it.index == row }) {
                    browsing.scrollToItem((row - 2).coerceAtLeast(0))
                }
            }
        }
        LaunchedEffect(query) { if (query.isNotBlank()) results.scrollToItem(0) }
        if (filtered.isEmpty()) Text(controlText(AppR.string.yj_no_match))
        LazyColumn(Modifier.fillMaxSize(), state = state) {
            itemsIndexed(filtered, key = { _, entry -> entry.index }) { _, (index, link) ->
                Row(Modifier.fillMaxWidth().padding(start = (levels[index].coerceAtMost(3) * 6).dp)) {
                    if (query.isBlank() && (levels.getOrNull(index + 1) ?: 0) > levels[index]) {
                        val closed = index in folded.value
                        val action = controlText(
                            if (closed) AppR.string.yj_outline_expand else AppR.string.yj_outline_collapse,
                        )
                        Text(
                            if (closed) "+" else "−",
                            Modifier.width(48.dp).heightIn(min = 48.dp).semantics {
                                contentDescription = action
                            }.clickable {
                                folded.value = if (closed) folded.value - index else folded.value + index
                            }.padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            val title = titles[index]
                            append(title)
                            val term = query.trim()
                            val start = title.indexOf(term, ignoreCase = true)
                            if (term.isNotEmpty() && start >= 0) {
                                addStyle(
                                    androidx.compose.ui.text.SpanStyle(
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        background = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                    ),
                                    start,
                                    start + term.length,
                                )
                            }
                        },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .semantics { selected = index == active }
                            .clickable {
                                seekJob?.cancel()
                                touched = true
                                clearAnchor()
                                strip?.reset()
                                val origin = current
                                if (navigator?.go(link) == true) {
                                    returnPoint = origin
                                    requestedSection = link.url().toString()
                                    current?.href?.toString()?.let { path ->
                                        if (resourceKey(path) == resourceKey(urls[index])) {
                                            refreshSection(path)
                                        }
                                    }
                                }
                                panel = 0
                            }.padding(vertical = 13.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            index == active -> MaterialTheme.colorScheme.primary
                            link.url().toString() in visited -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        fontWeight = if (index == active) androidx.compose.ui.text.font.FontWeight.Bold else null,
                    )
                }
            }
        }
    }

    @Composable
    private fun Options(content: @Composable () -> Unit) {
        val position = rememberScrollState()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(position),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
            if (position.canScrollForward || position.canScrollBackward) {
                val forward = position.canScrollForward
                val hint = controlText(if (forward) AppR.string.yj_more else AppR.string.yj_first)
                androidx.compose.material3.IconButton(
                    modifier = Modifier.semantics {
                        contentDescription = hint
                    },
                    onClick = {
                        scope.launch {
                            val next = position.value + position.viewportSize * 3 / 4
                            position.animateScrollTo(if (forward) next.coerceAtMost(position.maxValue) else 0)
                        }
                    },
                ) { Text(if (forward) "›" else "‹", fontSize = 20.sp) }
            }
        }
    }

    @Composable
    private fun LayoutControls() {
        var colorPicker by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(settings.contains("my.size")) }
        if (colorPicker) {
            var bg by remember { mutableStateOf("%06X".format(colors[6] and 0xffffff)) }
            var fg by remember { mutableStateOf("%06X".format(ink and 0xffffff)) }
            val back = bg.toIntOrNull(16)?.or(0xff000000.toInt())
            val front = fg.toIntOrNull(16)?.or(0xff000000.toInt())
            val valid = bg.length == 6 && fg.length == 6 && back != null && front != null &&
                androidx.core.graphics.ColorUtils.calculateContrast(front, back) >= 4.5
            GlassAlertDialog(
                onDismissRequest = { colorPicker = false },
                title = { Text("自定义纸张") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            bg,
                            {
                                bg =
                                    it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(6)
                            },
                            label = { Text("背景色 · RRGGBB") },
                            singleLine = true,
                            modifier = androidx.compose.ui.Modifier.glassInput(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            colors = glassInputColors(),
                        )
                        androidx.compose.material3.OutlinedTextField(
                            fg,
                            {
                                fg =
                                    it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(6)
                            },
                            label = { Text("文字色 · RRGGBB") },
                            singleLine = true,
                            modifier = androidx.compose.ui.Modifier.glassInput(),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            colors = glassInputColors(),
                        )
                        if (valid) {
                            Text(
                                "月光落在翻开的书页上。",
                                Modifier.fillMaxWidth().background(
                                    androidx.compose.ui.graphics.Color(back!!),
                                ).padding(12.dp),
                                color = androidx.compose.ui.graphics.Color(front!!),
                            )
                        } else {
                            Text("请填满六位，并提高文字与背景的对比度。")
                        }
                    }
                },
                confirmButton = {
                    GlassAction(
                        primary = true,
                        enabled = valid,
                        onClick = {
                            colors[6] = back!!
                            ink = front!!
                            settings.edit().putInt("customPaper", colors[6]).putInt("customInk", ink).apply()
                            paper = 6
                            original = false
                            colorPicker = false
                            reflow()
                        },
                    ) { Text("应用") }
                },
                dismissButton = { GlassChip(controlText(AppR.string.yj_cancel)) { colorPicker = false } },
            )
        }
        Column(
            Modifier.heightIn(max = 245.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Options {
                GlassChip("中央菜单 $menuWidth%") {
                    menuWidth = if (menuWidth >= 60) 20 else menuWidth + 10
                    settings.edit().putInt("menuWidth", menuWidth).apply()
                }
                GlassChip(controlText(AppR.string.yj_custom), selected = paper == 6) { colorPicker = true }
                listOf("白纸", "柔黄", "夜间", "暖白", "浅竹", "暮灰").forEachIndexed { index, label ->
                    GlassChip(label, selected = paper == index) {
                        paper = index
                        reflow()
                    }
                }
            }
            Options {
                GlassChip(if (saved) "更新方案" else "保存方案") {
                    settings.edit().putFloat("my.size", size).putFloat("my.margin", margin)
                        .putFloat("my.spacing", spacing).putFloat("my.paragraph", paragraph)
                        .putInt("my.indent", indent).putInt("my.font", font).putBoolean("my.bold", bold)
                        .putFloat(
                            "my.vertical",
                            vertical,
                        ).putBoolean("my.justify", justify).putBoolean("my.original", original).apply()
                    saved = true
                    android.widget.Toast.makeText(
                        this@EpubActivity,
                        "排版方案已保存",
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                }
                if (saved) {
                    GlassChip(controlText(AppR.string.yj_mine)) {
                        size = settings.getFloat("my.size", size)
                        margin = settings.getFloat("my.margin", margin)
                        spacing = settings.getFloat("my.spacing", spacing)
                        paragraph = settings.getFloat("my.paragraph", paragraph)
                        indent = settings.getInt("my.indent", indent)
                        font = settings.getInt("my.font", font)
                        bold = settings.getBoolean("my.bold", bold)
                        vertical = settings.getFloat("my.vertical", vertical)
                        justify = settings.getBoolean("my.justify", justify)
                        original = settings.getBoolean("my.original", original)
                        reflow()
                    }
                }
                listOf("紧凑", "舒展", "大字").forEachIndexed { index, label ->
                    GlassChip(label) {
                        original = false
                        size = listOf(1f, 1.15f, 1.45f)[index]
                        spacing = listOf(1.35f, 1.8f, 1.65f)[index]
                        paragraph = listOf(0.2f, 0.7f, 0.5f)[index]
                        indent = 2
                        reflow()
                    }
                }
                GlassChip(controlText(AppR.string.yj_original), selected = original) {
                    original = !original
                    reflow()
                }
                GlassChip(controlText(AppR.string.yj_reset)) {
                    original = false
                    font = 0
                    bold = false
                    justify = false
                    paragraph = -1f
                    indent = -1
                    vertical = 8f
                    size = 1.15f
                    spacing = 1.65f
                    margin = 1f
                    reflow()
                }
            }
            if (!original) {
                Options {
                    GlassChip(controlText(AppR.string.yj_justify), selected = justify) {
                        justify = !justify
                        reflow()
                    }
                    GlassChip(controlText(AppR.string.yj_bold), selected = bold) {
                        bold = !bold
                        reflow()
                    }
                }
                val previewFont = remember(font, localFont.lastModified()) {
                    when (font) {
                        1 -> androidx.compose.ui.text.font.FontFamily.Serif
                        2 -> androidx.compose.ui.text.font.FontFamily.SansSerif
                        3 -> runCatching {
                            androidx.compose.ui.text.font.FontFamily(
                                android.graphics.Typeface.createFromFile(localFont),
                            )
                        }.getOrNull()
                        else -> null
                    }
                }
                Text(
                    "山间明月，纸上清风。Aa 123",
                    fontFamily = previewFont,
                    fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                )
                Adjustment("字号", size, 0.75f..2.2f) { size = it }
                Adjustment("行距", spacing, 1.1f..2.5f) { spacing = it }
                Adjustment("段间距", paragraph.coerceAtLeast(0f), 0f..2f, paragraph < 0) { paragraph = it }
                Options {
                    listOf(-1 to "原缩进", 0 to "无缩进", 2 to "缩进两字").forEach { (value, text) ->
                        GlassChip(text, selected = indent == value) {
                            indent = value
                            reflow()
                        }
                    }
                }
                Options {
                    listOf("默认", "衬线", "无衬线", "本地字体").forEachIndexed { index, text ->
                        if (index != 3 || localFont.exists()) {
                            GlassChip(text, selected = font == index) {
                                font = index
                                reflow()
                            }
                        }
                    }
                    GlassChip(controlText(AppR.string.yj_font)) { picker.launch(arrayOf("*/*")) }
                }
            }
            Adjustment("左右边距", margin, 0.5f..2f) { margin = it }
            Adjustment("上下留白", vertical, 0f..32f, dpValue = true) { vertical = it }
        }
    }

    @Composable
    private fun Adjustment(
        label: String,
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        auto: Boolean = false,
        dpValue: Boolean = false,
        change: (Float) -> Unit,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface)
            val steps = if (dpValue) 15 else ((range.endInclusive - range.start) * 20).roundToInt() - 1
            GlassSlider(
                value,
                change,
                Modifier.weight(1f),
                valueRange = range,
                steps = steps,
                onValueChangeFinished = ::reflow,
            )
            val text = when {
                auto -> "原书"
                dpValue -> "${value.roundToInt()} dp"
                else -> "${(value * 100).roundToInt()}%"
            }
            Text(text, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
