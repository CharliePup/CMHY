package app.cmhy.core

/**
 * Ad blocking with EasyList-style filter lists. It understands the rules that do nearly all the work: "||host^" and
 * "||host/path" with their common options, exceptions to those, and element hiding. Anything else is skipped, because
 * a rule that is only half understood could break a page.
 */
class AdBlocker(lists: Sequence<String>) {
    private class Rule(val path: String, val thirdParty: Boolean, val requests: Boolean, val pages: Boolean, val on: List<String>, val notOn: List<String>)

    // Most rules are a bare host, so those are kept in plain sets instead of as objects.
    private val hosts = HashSet<String>()
    private val thirdPartyHosts = HashSet<String>()
    private val rules = HashMap<String, MutableList<Rule>>()
    private val exceptions = HashMap<String, MutableList<Rule>>()

    private val hideByName = HashSet<String>()
    private val hideAnywhere = ArrayList<String>()
    private val hideOn = HashMap<String, MutableList<String>>()
    private val showOn = HashMap<String, MutableList<String>>()

    var size = 0
        private set

    init {
        lists.forEach { line -> if (add(line.trim())) size++ }
    }

    private fun add(line: String): Boolean {
        if (line.isEmpty() || line[0] == '!' || line[0] == '[') return false
        val hash = line.indexOf('#')
        if (hash >= 0 && hash + 1 < line.length && line[hash + 1] in "#@?$%") return addHiding(line, hash)
        val exception = line.startsWith("@@")
        val body = if (exception) line.drop(2) else line
        if (!body.startsWith("||")) return false
        val dollar = body.lastIndexOf('$')
        val pattern = (if (dollar > 0) body.substring(2, dollar) else body.substring(2)).lowercase()
        val options = if (dollar > 0) body.substring(dollar + 1) else ""

        val end = pattern.indexOfFirst { it == '^' || it == '/' || it == '*' }
        val host = if (end < 0) pattern else pattern.substring(0, end)
        if (!host.contains('.') || !host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }) return false
        val path = when {
            end < 0 || pattern[end] == '*' -> return false
            pattern[end] == '^' -> if (end == pattern.lastIndex) "" else return false
            else -> pattern.substring(end).trimEnd('*', '^')
        }
        if ('*' in path || '^' in path || '|' in path) return false

        var third = false
        var popup = false
        var requests = false
        val on = ArrayList<String>()
        val notOn = ArrayList<String>()
        if (options.isNotEmpty()) for (o in options.split(',')) when {
            o == "third-party" || o == "3p" -> third = true
            o == "popup" || o == "document" || o == "doc" -> popup = true
            o == "all" -> { popup = true; requests = true }
            o.removePrefix("~") in REQUEST_TYPES -> requests = true
            o == "important" || o == "match-case" -> Unit
            o.startsWith("domain=") -> o.drop(7).split('|').forEach { if (it.startsWith("~")) notOn += it.drop(1) else on += it }
            else -> return false
        }
        if (!popup) requests = true
        if (!exception && path.isEmpty() && !popup && on.isEmpty() && notOn.isEmpty()) {
            if (third) thirdPartyHosts += host else hosts += host
        } else {
            (if (exception) exceptions else rules).getOrPut(host) { ArrayList(1) } += Rule(path, third, requests, popup, on, notOn)
        }
        return true
    }

    private fun addHiding(line: String, hash: Int): Boolean {
        val show = line.startsWith("#@#", hash)
        if (!show && !line.startsWith("##", hash)) return false
        val selector = line.substring(hash + if (show) 3 else 2)
        if (selector.isEmpty() || selector.startsWith("+js") || selector.startsWith("^") || selector.any { it == '{' || it == '}' } ||
            UNSUPPORTED.any { it in selector }
        ) return false
        val domains = line.substring(0, hash).lowercase().split(',').filter { it.isNotBlank() && !it.startsWith("~") }
        when {
            domains.isNotEmpty() -> domains.forEach { d -> (if (show) showOn else hideOn).getOrPut(d) { ArrayList(1) } += selector }
            show || hash > 0 -> return false
            SIMPLE.matches(selector) -> hideByName += selector
            else -> hideAnywhere += selector
        }
        return true
    }

    /** Whether a page on [pageHost] may not load [url]. */
    fun blocksRequest(url: String, pageHost: String): Boolean = blocked(url, pageHost, page = false)

    /** Whether [url] is an ad page that shouldn't be opened from [pageHost]. */
    fun blocksPage(url: String, pageHost: String): Boolean = blocked(url, pageHost, page = true)

    private fun blocked(url: String, pageHost: String, page: Boolean): Boolean {
        val host = hostOf(url)
        if (host.isEmpty()) return false
        val rest = url.substringAfter("://").drop(host.length).lowercase().let { if (it.startsWith(":")) it.dropWhile { c -> c != '/' } else it }
        val third = siteOf(host) != siteOf(pageHost)
        var hit = false
        for (h in parents(host)) {
            // Opening a page on a blocked host counts too, unless it is the site already being read.
            if (h in hosts || h in thirdPartyHosts) hit = hit || third || (!page && h in hosts)
            hit = hit || rules[h].matches(rest, third, pageHost, page)
            if (hit) break
        }
        return hit && parents(host).none { exceptions[it].matches(rest, third, pageHost, page) }
    }

    private fun List<Rule>?.matches(rest: String, third: Boolean, pageHost: String, page: Boolean): Boolean = this != null && any { r ->
        (if (page) r.pages else r.requests) && (!r.thirdParty || third) && rest.startsWith(r.path) &&
            (r.on.isEmpty() || r.on.any { under(pageHost, it) }) && r.notOn.none { under(pageHost, it) }
    }

    /** Selectors to hide on [pageHost], given the ids and classes the page uses, written as "#id" and ".class". */
    fun hidden(pageHost: String, names: Collection<String>): List<String> {
        val show = parents(pageHost).flatMap { showOn[it].orEmpty() }.toSet()
        val own = parents(pageHost).flatMap { hideOn[it].orEmpty() }.toList()
        return (own + names.filter { it in hideByName } + hideAnywhere).filter { it !in show }.distinct()
    }

    companion object {
        private val REQUEST_TYPES = setOf(
            "script", "image", "stylesheet", "xmlhttprequest", "xhr", "subdocument", "frame", "media", "font", "object", "websocket", "ping", "other",
        )
        private val UNSUPPORTED = listOf(":-abp", ":has-text", ":matches-", ":xpath", ":upward", ":style", ":remove", ":contains", ":min-text", ":nth-ancestor", ":watch")
        private val SIMPLE = Regex("[.#][A-Za-z0-9_-]+")

        fun hostOf(url: String): String =
            url.substringAfter("://", "").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@').substringBefore(':').lowercase()

        private fun parents(host: String): Sequence<String> =
            generateSequence(host) { h -> h.substringAfter('.', "").takeIf { '.' in it } }

        private fun under(host: String, domain: String) = host == domain || host.endsWith(".$domain")

        /** "a.b.example.co.uk" and "example.co.uk" are the same site. A short guess stands in for the full suffix list. */
        fun siteOf(host: String): String {
            val p = host.split('.')
            val n = if (p.size >= 3 && p.last().length == 2 && p[p.size - 2].length <= 3) 3 else 2
            return p.takeLast(n).joinToString(".")
        }
    }
}
