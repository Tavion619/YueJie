package eu.kanade.tachiyomi.ui.reader.epub

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

// The measuring view is not attached to the reader, its pager or its input listeners.
internal class PageSurvey(private val frame: View, private val font: java.io.File?) {
    private fun visible(view: View): WebView? {
        if (!view.isShown) return null
        if (view is WebView && view.getGlobalVisibleRect(android.graphics.Rect())) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) visible(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private suspend fun WebView.js(code: String): String? = suspendCancellableCoroutine { c ->
        evaluateJavascript(code) { if (c.isActive) c.resume(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun run(
        urls: List<String>,
        scroll: Boolean,
        idle: () -> Boolean,
        missing: (String) -> Boolean,
        allowed: () -> Boolean,
        record: (String, Int) -> Unit,
    ) {
        val sample = visible(frame) ?: return
        val width = sample.width
        val height = sample.height
        if (width <= 0 || height <= 0) return
        val probe = WebView(frame.context)
        try {
            probe.settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                useWideViewPort = true
                loadWithOverviewMode = true
                textZoom = sample.settings.textZoom
                mediaPlaybackRequiresUserGesture = true
            }
            probe.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            probe.layout(0, 0, width, height)
            val fontPath = "/.yj-font-" + java.util.UUID.randomUUID()
            val extra = withTimeoutOrNull(1500) {
                sample.js(
                    "document.getElementById('yj-reader-style')?.textContent || ''",
                )
            } ?: return
            val face = if (font?.isFile == true) {
                "@font-face{font-family:YJLocal;src:url($fontPath)}body,body p,body span{font-family:YJLocal!important}"
            } else {
                ""
            }
            val setup = """(()=>{const s=document.createElement('style');s.textContent=$extra+'$face';document.head.appendChild(s);
                document.querySelectorAll('p').forEach(p=>{if(/^[\u3000\u00a0]{2}/.test(p.textContent))p.classList.add('yj-spaced')});
                return document.body.offsetHeight;})()"""
            val measure = """(()=>{const d=document.documentElement,b=document.body,w=d.clientWidth;
                if(!b||!w||!innerHeight||document.readyState!=='complete'||document.fonts?.status==='loading')return 0;
                if(Array.from(document.images).some(i=>!i.complete||!i.naturalWidth))return 0;
                const h=Math.max(d.scrollHeight,b.scrollHeight),x=Math.max(d.scrollWidth,b.scrollWidth);
                if($scroll)return Math.ceil(h/innerHeight);
                if(x<=w+1&&h>d.clientHeight+4)return 0;
                return Math.abs(x/w-Math.round(x/w))<0.08?Math.round(x/w):0;})()"""
            var failures = 0
            for (href in urls) {
                if (!missing(href)) continue
                while (!idle()) delay(400)
                if (!allowed()) return
                val live = visible(frame) ?: return
                if (live.width != width || live.height != height) return
                val delegate = live.webViewClient
                val url = when {
                    href.startsWith("https://") || href.startsWith("http://") -> href
                    ':' !in href.substringBefore('/') -> "https://readium_package/" + href.trimStart('/')
                    else -> continue
                }.substringBefore('#')
                val done = CompletableDeferred<Boolean>()
                val broken = java.util.concurrent.atomic.AtomicBoolean()
                probe.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse {
                        if (font != null && request.url.path == fontPath &&
                            request.url.host == android.net.Uri.parse(url).host
                        ) {
                            val input = runCatching { font.inputStream() }.getOrNull()
                            if (input == null) broken.set(true)
                            return WebResourceResponse("font/ttf", null, input)
                        }
                        val result = runCatching { delegate.shouldInterceptRequest(live, request) }.getOrNull()
                        if (result == null || result.statusCode >= 400) broken.set(true)
                        return result ?: WebResourceResponse("text/plain", "UTF-8", null)
                    }
                    override fun onPageFinished(view: WebView, loaded: String) {
                        if (loaded == url) done.complete(true)
                    }
                }
                val total = withTimeoutOrNull(6000) {
                    probe.loadUrl(url)
                    done.await()
                    probe.js(setup)
                    var previous = 0
                    repeat(8) {
                        delay(55)
                        val n = probe.js(measure)?.toIntOrNull() ?: 0
                        if (n > 0 && n == previous && !broken.get()) return@withTimeoutOrNull n
                        previous = n
                    }
                    null
                }
                if (total != null) {
                    record(href, total)
                    failures = 0
                } else if (++failures >= 3) {
                    return
                }
                delay(75)
            }
        } finally {
            probe.stopLoading()
            probe.webViewClient = WebViewClient()
            probe.destroy()
        }
    }
}
