import app.cmhy.core.*
import java.io.File

/** Checks ad and redirect blocking. Arguments: filter lists, such as easylist.txt and uBlock Origin's filters.txt. */
fun main(args: Array<String>) {
    fun check(name: String, ok: Boolean) { println((if (ok) "ok   " else "FAIL ") + name); if (!ok) failed = true }
    val ads = AdBlocker(sequenceOf("||evil-ads.com^", "||pop.net^\$popup", "||tracker.io^\$third-party"))
    val r = SiteRules(); val page = "https://site.com/watch"
    fun s(u: String, g: Boolean, link: String?, trusted: Boolean = false, redirect: Boolean = false, rules: SiteRules = r, pg: String = page) =
        Guard.stops(u, pg, g, link, trusted, redirect, rules, ads)
    check("same site", s("https://www.site.com/b", false, null) == null)
    check("script jump", s("https://other.org/", false, null) != null)
    check("hijacked tap", s("https://other.org/", true, null) != null)
    check("real link", s("https://other.org/x", true, "https://other.org/x") == null)
    check("link swapped", s("https://bad.org/", true, "https://site.com/b") != null)
    check("ad link", s("https://evil-ads.com/x", true, "https://evil-ads.com/x")!!.isAd)
    check("typed address may move", s("https://other.org/", false, null, true, true) == null)
    check("typed page's script may not", s("https://other.org/", false, null, true, false) != null)
    check("pair allowed", s("https://other.org/", false, null, rules = SiteRules(allowed = setOf("site.com>other.org"))) == null)
    check("pair is one way", s("https://third.org/", false, null, rules = SiteRules(allowed = setOf("site.com>other.org"))) != null)
    check("site allowed", s("https://other.org/", false, null, rules = SiteRules(jumpsOn = setOf("site.com"))) == null)
    check("request blocked", Guard.stopsRequest("https://a.evil-ads.com/x.js", page, r, ads))
    check("request allowed pair", !Guard.stopsRequest("https://a.evil-ads.com/x.js", page, SiteRules(allowed = setOf("site.com>evil-ads.com")), ads))
    check("ads off", !Guard.stopsRequest("https://a.evil-ads.com/x.js", page, SiteRules(adsOff = setOf("site.com")), ads))

    check("address", Guard.address("example.com/a") == "https://example.com/a" && Guard.address("how to cook").contains("q=how+to+cook") && Guard.address("http://x.y") == "http://x.y")
    check("ip address", Guard.address("192.168.1.5:8080/x") == "https://192.168.1.5:8080/x")
    val t0 = System.currentTimeMillis()
    val el = AdBlocker(args.asSequence().flatMap { File(it).readLines() })
    println("${el.size} rules in ${System.currentTimeMillis() - t0} ms")
    check("real lists block ads", listOf("https://securepubads.g.doubleclick.net/tag/js/gpt.js", "https://pagead2.googlesyndication.com/x.js").all { el.blocksRequest(it, "site.com") })
    check("real lists leave normal sites alone", listOf("https://cdn.jsdelivr.net/npm/vue", "https://github.com/a/b", "https://fonts.gstatic.com/s/x.woff2").none { el.blocksRequest(it, "site.com") || el.blocksPage(it, "site.com") })
    if (failed) kotlin.system.exitProcess(1)
}

private var failed = false
