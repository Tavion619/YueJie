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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import eu.kanade.presentation.glass.GlassButton
import eu.kanade.presentation.glass.GlassChip
import eu.kanade.presentation.glass.GlassSurface
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import java.io.File
import kotlin.math.roundToInt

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
    )
    private val localFont get() = File(filesDir, "reader-font.ttf")
    private var fontData: String? = null
    private var visual by mutableStateOf("")
    private val counts = mutableMapOf<String, Int>()
    private var countSignature = ""
    private var surveyJob: Job? = null
    private var measured by mutableStateOf(0)
    private var countEpoch by mutableStateOf(0)

    private fun startSurvey() {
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
                    PageSurvey(findViewById(frameId)).run(targets, scroll, ::idle, { it !in counts }, {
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
                        val link = opened.publication.contentsLinks().first { it.url().toString() == href }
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
        theme = listOf(Theme.LIGHT, Theme.SEPIA, Theme.DARK, Theme.LIGHT, Theme.LIGHT, Theme.DARK)[paper],
    )

    private fun applyPaper() {
        window.decorView.setBackgroundColor(colors[paper])
        findViewById<View>(frameId)?.setBackgroundColor(colors[paper])
        updateSystemBars()
    }

    private fun updateSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = paper != 2
        controller.isAppearanceLightNavigationBars = paper != 2
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val bars = WindowInsetsCompat.Type.systemBars()
        if (panel == 0 && !failed) controller.hide(bars) else controller.show(bars)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isFinishing) updateSystemBars()
    }

    private fun stylePage() {
        styleJob?.cancel()
        styleJob = lifecycleScope.launch {
            val nav = navigator ?: return@launch
            val custom = if (!original && font == 3) {
                fontData ?: withContext(Dispatchers.IO) {
                    optional { android.util.Base64.encodeToString(localFont.readBytes(), android.util.Base64.NO_WRAP) }
                }?.also { fontData = it }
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
                        var offset = 0
                        while (offset < custom.length) {
                            val chunk = custom.substring(offset, minOf(offset + 131072, custom.length))
                            nav.evaluateJavascript("void(window.yjFontBuffer+='$chunk')")
                            offset += chunk.length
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

    private fun reflow() {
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
                    savedAnchor?.takeIf { anchorHref == href } ?: optional {
                        nav.evaluateJavascript(ReadingAnchor.capture)?.takeIf { it.startsWith("[") }
                    }
                } else {
                    null
                }
                savedAnchor = anchor
                anchorHref = href
                strip?.reset()
                layoutScroll = scroll
                applyLayout()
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
                if (layoutEpoch == epoch) reflowing = false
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
                    rememberCount(opened, href, totalPages)
                    visual = if (order.all { it.url().toString() in counts }) {
                        val offset = order.takeWhile {
                            it.url().toString() != href
                        }.sumOf { counts.getValue(it.url().toString()) }
                        "全书 ${offset + page}/${order.sumOf { counts.getValue(it.url().toString()) }}"
                    } else {
                        "本节 $page/$totalPages"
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
                if (panel == 0 && x !in 0.3f..0.7f) {
                    if (scroll) return true
                    clearAnchor()
                }
                when {
                    panel != 0 -> panel = 0
                    x in 0.3f..0.7f -> panel = 1
                    SystemClock.uptimeMillis() - turnTime >= 180 -> {
                        turnTime = SystemClock.uptimeMillis()
                        touched = true
                        if (x < 0.3f) nav.goBackward() else nav.goForward()
                    }
                }
                return true
            }
        })
        var localIndex = emptyList<List<Locator>>()
        if (opened.onlinePositions == null) {
            lifecycleScope.launch {
                localIndex = withContext(Dispatchers.IO) {
                    optional { opened.publication.positionsByReadingOrder() }.orEmpty()
                }
                current = current?.let { alignPosition(order, localIndex, it) }
            }
        }
        opened.onlinePositions?.let { positions ->
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { optional { positions.refresh() } }
                if (positions.ready) {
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
            while (book === opened && !failed) {
                delay(15000)
                if (book !== opened || failed || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                if (connectivity.activeNetwork != null) optional { opened.progress.retryPending(opened.publication) }
            }
        }
        lifecycleScope.launch {
            nav.currentLocator.collect { loc ->
                val changed = current?.href != loc.href
                preciseLocation = opened.onlinePositions?.ready != false
                current = opened.onlinePositions?.align(loc) ?: alignPosition(order, localIndex, loc)
                if (!restored && !touched && scroll && loc.href == initial?.href) {
                    restored = true
                    opened.progress.seam()?.let { (index, ratio) ->
                        val owner = order.indexOfFirst { it.url() == loc.href }
                        if (owner == index || owner == index + 1) {
                            restoreJob = lifecycleScope.launch {
                                val controller = strip ?: ChapterStrip(findViewById(frameId)).also { strip = it }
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
                    if (!opened.downloaded && !opened.progress.privateMode) {
                        warmJob = launch(Dispatchers.IO) {
                            delay(1800)
                            val index = order.indexOfFirst { it.url() == loc.href }
                            if (index >= 0) order.getOrNull(index + 1)?.let { opened.warm(it.url()) }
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
            val controller = strip ?: ChapterStrip(findViewById(frameId)).also { strip = it }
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
        if (navigator != null) timer = SystemClock.elapsedRealtime()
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
        LaunchedEffect(panel != 0 || failed) { updateSystemBars() }
        LaunchedEffect(auto, panel, failed) {
            if (!auto || panel != 0 || failed || !scroll) return@LaunchedEffect
            val controller = strip ?: ChapterStrip(findViewById(frameId)).also { strip = it }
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
        if (panel != 0 || failed || opacity > 0f) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { panel = 0 })
        }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
            if (info && panel == 0 && !failed && opened != null && current != null) {
                var clock by remember { mutableStateOf("") }
                LaunchedEffect(infoMask) {
                    while (true) {
                        val battery = getSystemService(android.os.BatteryManager::class.java)
                            ?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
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
                        delay(15000)
                    }
                }
                val title = remember(current?.href) {
                    opened.publication.contentsLinks().firstOrNull {
                        resourceKey(it.url().toString()) == resourceKey(current?.href.toString())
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
                        if (paper == 2 ||
                            paper == 5
                        ) {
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
                        GlassChip("返回") { finish() }
                    }
                }
            } else if (opened != null && (visible || opacity > 0f)) {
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
                        GlassChip("返回") { finish() }
                        Text(
                            opened.title,
                            Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        GlassChip("工具", selected = panel == 4) { panel = if (panel == 4) 1 else 4 }
                        GlassChip("收起") { panel = 0 }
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
                                    desk?.Panel(
                                        loc,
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
                                            reflow()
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
                            GlassChip("目录") { panel = 2 }
                            returnPoint?.let { origin ->
                                GlassChip("返回原处") {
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
                            GlassChip("排版", selected = panel == 3) { panel = if (panel == 3) 1 else 3 }
                            GlassChip("分页", selected = !scroll) {
                                scroll = false
                                reflow()
                            }
                            GlassChip("滚动", selected = scroll) {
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
                        ).padding(horizontal = 18.dp),
                    ) {
                        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("目录", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            GlassChip("收起") { panel = 0 }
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
                rememberCount(opened, href, total)
                visual = if (order.all { it.url().toString() in counts }) {
                    val offset = order.take(idx).sumOf { counts.getValue(it.url().toString()) }
                    val sum = order.sumOf { counts.getValue(it.url().toString()) }
                    "全书 ${offset + number}/$sum"
                } else {
                    "本节 $number/$total"
                }
                break
            }
        }
        val status by opened.progress.status.collectAsState()
        val conflict by opened.progress.conflict.collectAsState()
        conflict?.let { remote ->
            val percent = remote.locations.totalProgression?.let { " ${(it * 1000).roundToInt() / 10.0}%" }.orEmpty()
            Options {
                GlassChip("保留本机") { current?.let { opened.progress.chooseLocal(it) } }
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
                visual.takeIf { it.isNotBlank() }?.let { if (scroll) it.replace("本节", "本节屏数") else it },
                "已下载".takeIf { opened.downloaded },
                status,
                "已计 $measured/${opened.publication.readingOrder.size} 节".takeIf {
                    measured in 2 until opened.publication.readingOrder.size && !opened.progress.privateMode
                },
            ).joinToString(" · ")
        }
        Text(
            (if (preciseLocation) "" else "约 ") + "${(value * 1000).roundToInt() / 10.0}%  ·  $label",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Slider(value = value, onValueChange = { target = it }, onValueChangeFinished = {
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
        })
    }

    @Composable
    private fun Contents(opened: Book) {
        val entries = remember(opened) {
            fun flatten(links: List<Link>): List<Link> = links.flatMap { listOf(it) + flatten(it.children) }
            flatten(opened.publication.tableOfContents).ifEmpty { opened.publication.readingOrder }
        }
        val matches = entries.indices.filter {
            resourceKey(entries[it].url().toString()) ==
                resourceKey(current?.href.toString())
        }
        var active by remember(current) { mutableStateOf(matches.firstOrNull() ?: -1) }
        LaunchedEffect(current) {
            if (matches.size > 1) {
                val anchors = org.json.JSONArray(matches.map { entries[it].url().toString().substringAfter('#', "") })
                val script = """
                    (()=>{let found=0; $anchors.forEach((a,i)=>{
                      const e=document.getElementById(decodeURIComponent(a));if(!e)return;
                      const r=e.getBoundingClientRect();
                      if(r.left<=innerWidth*0.5 && r.top<=innerHeight*0.4)found=i;
                    });return found})()
                """.trimIndent()
                val index = optional { navigator?.evaluateJavascript(script)?.toIntOrNull() }
                active = matches.getOrNull(index ?: 0) ?: active
            }
        }
        val query = contentsQuery
        androidx.compose.material3.OutlinedTextField(
            query,
            { contentsQuery = it },
            Modifier.fillMaxWidth(),
            trailingIcon = {
                if (query.isNotEmpty()) Text("清空", Modifier.clickable { contentsQuery = "" }.padding(6.dp))
            },
            singleLine = true,
            placeholder = { Text("搜索章节") },
        )
        val filtered = remember(query, entries) {
            entries.withIndex().filter { it.value.title.orEmpty().contains(query.trim(), true) }
        }
        val state = rememberLazyListState((active - 2).coerceAtLeast(0))
        LaunchedEffect(active, query) {
            if (filtered.isEmpty()) return@LaunchedEffect
            val target = filtered.indexOfFirst { it.index == active }.coerceAtLeast(0)
            state.scrollToItem(target)
            val layout = state.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == target } ?: return@LaunchedEffect
            state.scrollToItem(target, -((layout.viewportSize.height - row.size) / 2).coerceAtLeast(0))
        }
        if (filtered.isEmpty()) Text("没有匹配章节")
        LazyColumn(Modifier.fillMaxSize(), state = state) {
            itemsIndexed(filtered) { _, (index, link) ->
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        val title = link.title ?: "第 ${index + 1} 节"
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
                    Modifier.fillMaxWidth().clickable {
                        seekJob?.cancel()
                        touched = true
                        clearAnchor()
                        strip?.reset()
                        val origin = current
                        if (navigator?.go(link) == true) returnPoint = origin
                        panel = 0
                    }.padding(vertical = 13.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (index ==
                        active
                    ) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }

    @Composable
    private fun Options(content: @Composable () -> Unit) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }

    @Composable
    private fun LayoutControls() {
        Column(
            Modifier.heightIn(max = 245.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Options {
                listOf("白纸", "柔黄", "夜间", "暖白", "浅竹", "暮灰").forEachIndexed { index, label ->
                    GlassChip(label, selected = paper == index) {
                        paper = index
                        reflow()
                    }
                }
            }
            Options {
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
                GlassChip("原书排版", selected = original) {
                    original = !original
                    reflow()
                }
                GlassChip("恢复默认") {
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
                    GlassChip("两端对齐", selected = justify) {
                        justify = !justify
                        reflow()
                    }
                    GlassChip("加粗", selected = bold) {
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
                    GlassChip("导入字体") { picker.launch(arrayOf("*/*")) }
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
            Slider(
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
