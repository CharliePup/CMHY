package app.cmhy.core

import java.net.URLEncoder

/** A page change or pop-up that was stopped. */
data class Stopped(val url: String, val fromSite: String, val isAd: Boolean) {
    val toSite: String get() = AdBlocker.siteOf(AdBlocker.hostOf(url))
}

/** What the user has allowed. [allowed] holds "from>to" pairs of sites. */
class SiteRules(val adsOff: Set<String> = emptySet(), val jumpsOn: Set<String> = emptySet(), val allowed: Set<String> = emptySet()) {
    fun allows(from: String, to: String) = "$from>$to" in allowed
}

object Guard {
    /** Search pages exist to send you elsewhere. */
    private val SEARCH = setOf("duckduckgo.com", "google.com", "bing.com")

    /**
     * Decides whether the page may be replaced by [url]. A move to another site goes ahead only when the finger was on
     * a link to that site. Scripts, taps on empty areas and pictures that lead elsewhere are stopped, and the user can
     * let them through.
     */
    fun stops(
        url: String, page: String, gesture: Boolean, tappedLink: String?, trusted: Boolean, redirect: Boolean,
        rules: SiteRules, ads: AdBlocker?,
    ): Stopped? {
        val here = AdBlocker.siteOf(AdBlocker.hostOf(page))
        val there = AdBlocker.siteOf(AdBlocker.hostOf(url))
        if (here.isEmpty() || here == there || here in rules.jumpsOn || rules.allows(here, there)) return null
        // An address the user typed or a bookmark may move to wherever it likes to live.
        if (trusted && redirect) return null
        if (here !in rules.adsOff && ads?.blocksPage(url, AdBlocker.hostOf(page)) == true) return Stopped(url, here, true)
        if (here in SEARCH && gesture) return null
        if (gesture && tappedLink != null && AdBlocker.siteOf(AdBlocker.hostOf(tappedLink)) == there) return null
        return Stopped(url, here, false)
    }

    fun stopsRequest(url: String, page: String, rules: SiteRules, ads: AdBlocker?): Boolean {
        val host = AdBlocker.hostOf(page)
        val here = AdBlocker.siteOf(host)
        if (ads == null || here in rules.adsOff) return false
        return ads.blocksRequest(url, host) && !rules.allows(here, AdBlocker.siteOf(AdBlocker.hostOf(url)))
    }

    /** Turns what was typed into an address, or a search when it doesn't look like one. */
    fun address(typed: String): String {
        val t = typed.trim()
        if (t.startsWith("http://", true) || t.startsWith("https://", true)) return t
        val host = t.substringBefore('/').substringBefore('?').substringBefore(':')
        val looksLikeHost = ' ' !in t && host.contains('.') && !host.startsWith('.') && !host.endsWith('.') &&
            host.all { it.isLetterOrDigit() || it == '.' || it == '-' }
        return if (looksLikeHost) "https://$t" else "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8")
    }
}
