package app.cmhy

import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.cmhy.core.AdBlocker
import app.cmhy.core.Guard
import app.cmhy.core.SiteRules
import app.cmhy.core.Stopped
import app.cmhy.ui.BrowserScreen
import app.cmhy.ui.CmhyTheme

/** A file a page offers, before the user agrees to it. */
data class Offer(val url: String, val name: String, val size: Long)

/** The built-in browser. One page at a time: links for new tabs open in place, and Back returns. */
class BrowserActivity : ComponentActivity(), GuardedWeb.Events {
    lateinit var web: GuardedWeb
        private set
    var url by mutableStateOf("")
        private set
    var percent by mutableIntStateOf(0)
        private set
    var blocked by mutableIntStateOf(0)
        private set
    /** The last thing that was stopped, until it's answered or dismissed. */
    var stop by mutableStateOf<Stopped?>(null)
    var app by mutableStateOf<String?>(null)
    var offer by mutableStateOf<Offer?>(null)
    var full by mutableStateOf<View?>(null)
        private set
    var unsafe by mutableStateOf<String?>(null)
        private set
    var ready by mutableStateOf(false)
        private set
    var rules by mutableStateOf(SiteRules())
        private set
    private var seen = false
    private var leaveFull: WebChromeClient.CustomViewCallback? = null
    private var answer: ValueCallback<Array<Uri>>? = null
    private val chooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        answer?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        answer = null
    }

    val site get() = AdBlocker.siteOf(AdBlocker.hostOf(url))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val start = savedInstanceState?.getString("url") ?: intent.getStringExtra("url").orEmpty()
        if (!start.startsWith("http://", true) && !start.startsWith("https://", true)) return finish()
        rules = cmhy.prefs.rules
        web = GuardedWeb(this, this)
        web.rules = rules
        url = start
        setContent { CmhyTheme { BrowserScreen(this) } }
        // The first page waits for the filters, so it isn't the one that gets through.
        AdBlockLists.whenReady(this) { if (!isDestroyed) { ready = true; web.open(start) } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("url", url)
    }

    override fun onPause() { super.onPause(); if (::web.isInitialized) web.onPause() }
    override fun onResume() { super.onResume(); if (::web.isInitialized) web.onResume() }

    override fun onDestroy() {
        answer?.onReceiveValue(null)
        answer = null
        if (::web.isInitialized) {
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.destroy()
        }
        super.onDestroy()
    }

    // What the page does

    override fun page(url: String) {
        if (AdBlocker.siteOf(AdBlocker.hostOf(url)) != site) { stop = null; app = null }
        this.url = url
        unsafe = null
    }
    override fun visible() { seen = true }
    override fun progress(percent: Int) { this.percent = percent }
    override fun stopped(s: Stopped) { stop = s; app = null }
    override fun blockedCount(n: Int) { blocked = n }
    override fun outside(uri: String) { app = uri; stop = null }
    override fun insecure(host: String) { unsafe = host }

    override fun gone() {
        Toast.makeText(this, "That page used too much memory and was closed", Toast.LENGTH_LONG).show()
        finish()
    }

    override fun download(url: String, disposition: String?, type: String?, size: Long) {
        if (!url.startsWith("http", true)) {
            say("This site makes the file inside the page. Use \"Open in another browser\" to save it.")
            return
        }
        // With a type this vague, the ending in the address is a better guide than Android's ".bin".
        val kind = type?.takeIf { it != "application/octet-stream" && it != "application/force-download" && it != "binary/octet-stream" }
        offer = Offer(url, URLUtil.guessFileName(url, disposition, kind), size)
    }

    override fun choose(answer: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        this.answer?.onReceiveValue(null)
        this.answer = answer
        return try {
            chooser.launch(params.createIntent())
            true
        } catch (e: ActivityNotFoundException) {
            this.answer = null
            false
        }
    }

    override fun fullscreen(view: View?, leave: WebChromeClient.CustomViewCallback?) {
        full = view
        leaveFull = leave
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (view != null) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Turning the phone turns the video, even when rotation is locked.
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // What the user does

    fun back() {
        if (full != null) leaveFull?.onCustomViewHidden()
        else if (ready && web.canGoBack()) web.goBack()
        else finish()
    }

    fun go(typed: String) {
        if (typed.isBlank()) return
        stop = null
        app = null
        web.open(Guard.address(typed))
    }

    /** Lets a stopped page through, once or every time this site asks. */
    fun allow(always: Boolean) {
        val s = stop ?: return
        stop = null
        if (always) change(SiteRules(rules.adsOff, rules.jumpsOn, rules.allowed + "${s.fromSite}>${s.toSite}"))
        web.open(s.url)
    }

    fun ads(block: Boolean) {
        change(SiteRules(if (block) rules.adsOff - site else rules.adsOff + site, rules.jumpsOn, rules.allowed))
        web.reload()
    }

    fun jumps(block: Boolean) = change(SiteRules(rules.adsOff, if (block) rules.jumpsOn - site else rules.jumpsOn + site, rules.allowed))

    private fun change(r: SiteRules) {
        rules = r
        web.rules = r
        cmhy.prefs.rules = r
    }

    /** Hands a magnet link or similar to the app for it. */
    fun openApp() {
        val uri = app ?: return
        app = null
        val i = try {
            Intent.parseUri(uri, if (uri.startsWith("intent:")) Intent.URI_INTENT_SCHEME else 0)
        } catch (e: java.net.URISyntaxException) {
            return
        }
        // A page may name an address, but not pick which part of which app gets it.
        i.addCategory(Intent.CATEGORY_BROWSABLE)
        i.component = null
        i.selector = null
        i.flags = 0
        try {
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            say("No app on this phone can open that link")
        } catch (e: SecurityException) {
            say("That app didn't accept the link")
        }
    }

    /** A link straight to a file leaves nothing to look at, so the browser closes again. */
    fun decline() {
        offer = null
        if (!seen) finish()
    }

    fun save(o: Offer) {
        try {
            val r = DownloadManager.Request(Uri.parse(o.url))
                .setTitle(o.name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, o.name)
                .addRequestHeader("User-Agent", web.settings.userAgentString)
                .addRequestHeader("Referer", url)
            CookieManager.getInstance().getCookie(o.url)?.let { r.addRequestHeader("Cookie", it) }
            getSystemService(DownloadManager::class.java).enqueue(r)
            say("Downloading to your Downloads folder")
        } catch (e: RuntimeException) {
            say("The download couldn't start")
        }
        decline()
    }

    fun share() = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))

    fun copy() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link", url))
        if (Build.VERSION.SDK_INT < 33) say("Link copied")
    }

    fun elsewhere() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            say("No other browser found")
        }
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    companion object {
        fun open(from: Activity, url: String) = from.startActivity(Intent(from, BrowserActivity::class.java).putExtra("url", url))
    }
}
