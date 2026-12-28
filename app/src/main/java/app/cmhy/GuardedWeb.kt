package app.cmhy

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.net.Uri
import android.net.http.SslError
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import app.cmhy.core.AdBlocker
import app.cmhy.core.Guard
import app.cmhy.core.SiteRules
import app.cmhy.core.Stopped
import java.io.ByteArrayInputStream
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The browser that links open in. It blocks ads and stops redirects and pop-ups. Shares its approach with CharlieCast. */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class GuardedWeb(context: Context, private val events: Events) : WebView(context) {
    interface Events {
        fun page(url: String) {}
        /** Something of the page can be seen. */
        fun visible() {}
        fun progress(percent: Int) {}
        fun stopped(s: Stopped) {}
        fun blockedCount(n: Int) {}
        fun fullscreen(view: View?, leave: WebChromeClient.CustomViewCallback?) {}
        fun gone() {}
        /** The page wants another app, for a magnet link for example. */
        fun outside(uri: String) {}
        fun download(url: String, disposition: String?, type: String?, size: Long) {}
        fun choose(answer: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean = false
        fun insecure(host: String) {}
    }

    @Volatile var rules = SiteRules()
    @Volatile var address = ""
        private set
    private val mobileAgent: String
    var desktop = false
        private set

    /** Sites whose requests were blocked on this page, with how often. */
    val blockedSites = LinkedHashMap<String, Int>()
    private var trusted = false
    private var dead = false

    init {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(true) // So pop-ups can be told apart from links.
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        // Some sites turn away apps that show web pages, so it calls itself Chrome, which is what it is underneath.
        mobileAgent = settings.userAgentString.replace("; wv", "").replace("Version/4.0 ", "")
        settings.userAgentString = mobileAgent
        webViewClient = Client()
        webChromeClient = Chrome()
        setDownloadListener { url, _, disposition, type, size -> events.download(url, disposition, type, size) }
    }

    /** Asks for the version of the site made for computers. */
    fun desktop(on: Boolean) {
        desktop = on
        val chrome = Regex("Chrome/[\\d.]+").find(mobileAgent)?.value ?: "Chrome/140.0.0.0"
        settings.userAgentString = if (on) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36" else mobileAgent
        reload()
    }

    /** Opens an address the user chose. It may redirect until it settles. */
    fun open(url: String) {
        trusted = true
        if (AdBlocker.hostOf(address).isEmpty()) address = url
        loadUrl(url)
    }

    private fun enter(url: String) {
        address = url
        events.page(url)
    }

    private fun tappedLink(): String? = hitTestResult.takeIf { it.type == HitTestResult.SRC_ANCHOR_TYPE }?.extra

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            val web = url.startsWith("http://", true) || url.startsWith("https://", true)
            // Frames inside the page only matter when they try to open another app.
            if (!request.isForMainFrame) return !web && request.url.scheme?.lowercase() !in INSIDE
            if (!web) {
                if (request.hasGesture() && request.url.scheme?.lowercase() !in INSIDE) events.outside(url)
                return true
            }
            val s = Guard.stops(url, address, request.hasGesture(), tappedLink(), trusted, request.isRedirect, rules, AdBlockLists.blocker)
            if (s != null) events.stopped(s)
            // A move to another site that was let through may redirect too. One inside this site may not lead away.
            else if (!request.isRedirect) trusted = AdBlocker.siteOf(AdBlocker.hostOf(url)) != AdBlocker.siteOf(AdBlocker.hostOf(address))
            return s != null
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            if (request.isForMainFrame) return null
            val url = request.url.toString()
            val page = address
            if (Guard.stopsRequest(url, page, rules, AdBlockLists.blocker)) {
                post {
                    if (page == address) {
                        blockedSites.merge(AdBlocker.siteOf(AdBlocker.hostOf(url)), 1, Int::plus)
                        events.blockedCount(blockedSites.values.sum())
                    }
                }
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            blockedSites.clear()
            events.blockedCount(0)
            enter(url)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            trusted = false
            events.visible()
            hideAds()
        }

        override fun onPageFinished(view: WebView, url: String) {
            hideAds()
            postDelayed({ if (!dead) hideAds() }, 1500) // Some ads are added late.
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = enter(url)

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            if (error.url == view.url || AdBlocker.hostOf(error.url) == AdBlocker.hostOf(address)) events.insecure(AdBlocker.hostOf(error.url))
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            events.gone()
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = events.progress(newProgress)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) = events.fullscreen(view, callback)
        override fun onHideCustomView() = events.fullscreen(null, null)

        override fun onShowFileChooser(view: WebView, answer: ValueCallback<Array<Uri>>, params: FileChooserParams) = events.choose(answer, params)

        /** Pages use this to trap you, so the answer is always "leave". */
        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
            result.confirm()
            return true
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture) return false
            val link = tappedLink()
            // The new window is only used to learn where it wants to go. It is never shown.
            val probe = WebView(context)
            probe.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(p: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (!dead && url.startsWith("http", true)) {
                        val s = Guard.stops(url, address, true, link, false, false, rules, AdBlockLists.blocker)
                        if (s != null) events.stopped(s) else open(url)
                    }
                    else if (!dead && request.url.scheme?.lowercase() !in INSIDE) events.outside(url)
                    p.post { p.destroy() }
                    return true
                }
            }
            (resultMsg.obj as WebViewTransport).webView = probe
            resultMsg.sendToTarget()
            return true
        }
    }

    /** Hides the empty boxes and the ads that come from the site itself. */
    private fun hideAds() {
        if (dead) return
        val at = address
        val host = AdBlocker.hostOf(at)
        val b = AdBlockLists.blocker ?: return
        if (AdBlocker.siteOf(host) in rules.adsOff) return
        evaluateJavascript(
            "(function(){var s={};document.querySelectorAll('[class],[id]').forEach(function(e){if(e.id)s['#'+e.id]=1;" +
                "e.classList.forEach(function(c){s['.'+c]=1})});return Object.keys(s)})()",
        ) { json ->
            val names = try {
                JSONArray(json).let { a -> (0 until a.length()).map { a.getString(it) } }
            } catch (e: JSONException) {
                emptyList()
            }
            if (dead || at != address) return@evaluateJavascript
            // One rule each, so a selector this WebView doesn't know can't cancel the others.
            val css = b.hidden(host, names).joinToString("\n") { "$it{display:none!important}" }
            if (css.isNotEmpty()) evaluateJavascript(
                "(function(){var i='cmhy-hide',e=document.getElementById(i);if(!e){e=document.createElement('style');e.id=i;" +
                    "(document.head||document.documentElement).appendChild(e)}e.textContent=${JSONObject.quote(css)}})()", null,
            )
        }
    }

    private companion object {
        /** Addresses a page uses within itself, which no other app could open. */
        val INSIDE = setOf("about", "blob", "data", "javascript", "file", "content")
    }

    override fun destroy() {
        dead = true
        super.destroy()
    }
}
