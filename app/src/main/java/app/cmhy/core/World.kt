package app.cmhy.core


enum class Group(val title: String) { START("Start here"), LISTS("Lists"), TOOLS("Tools"), MORE("More"), POSTS("News"), HIDDEN("Private") }

/** A page as the app knows it before downloading anything. [file] is its path in the FMHY repository's docs folder. */
class Known(val id: String, val title: String, val emoji: String, val blurb: String, val group: Group, val file: String = "$id.md")

class Page(val id: String, val title: String, val emoji: String, val blurb: String, val group: Group, val date: String?, val sections: List<Section>) {
    val count = sections.sumOf { it.entries.size }
    /** Guides and posts are read from top to bottom rather than browsed. */
    val reading = count < 25 || group == Group.POSTS || group == Group.START
}

object Pages {
    const val HIDDEN = "hidden"
    const val GRADING = "grading"

    val known = listOf(
        Known("beginners-guide", "Beginners Guide", "📚", "How to stay safe, and answers to common questions", Group.START),
        Known("privacy", "Adblocking & Privacy", "📛", "Adblockers, VPNs, proxies, antivirus", Group.LISTS),
        Known("ai", "Artificial Intelligence", "🤖", "Chatbots, image and text generators", Group.LISTS),
        Known("video", "Movies, TV & Anime", "📺", "Stream, download, torrent", Group.LISTS),
        Known("audio", "Music, Podcasts & Radio", "🎵", "Stream, download, audio tools", Group.LISTS),
        Known("gaming", "Gaming & Emulation", "🎮", "Games, ROMs, emulators", Group.LISTS),
        Known("reading", "Books, Comics & Manga", "📗", "Books, magazines, newspapers", Group.LISTS),
        Known("downloading", "Downloading", "💾", "Download and software sites", Group.LISTS),
        Known("torrenting", "Torrenting", "🌀", "Clients, sites, trackers", Group.LISTS),
        Known("educational", "Educational", "🧠", "Courses, documentaries, learning", Group.LISTS),
        Known("mobile", "Android & iOS", "📱", "Apps, jailbreaking, emulators", Group.LISTS),
        Known("linux-macos", "Linux & macOS", "🐧", "Apps, software sites, gaming", Group.LISTS),
        Known("non-english", "Non-English", "🌏", "Sites in other languages", Group.LISTS),
        Known("misc", "Miscellaneous", "📂", "News, health, food, fun", Group.LISTS),
        Known("system-tools", "System Tools", "💻", "Windows, hardware, customization", Group.TOOLS),
        Known("file-tools", "File Tools", "🗃️", "Download managers, file hosts", Group.TOOLS),
        Known("internet-tools", "Internet Tools", "🔗", "Browsers, extensions, search", Group.TOOLS),
        Known("social-media-tools", "Social Media Tools", "💬", "Discord, Reddit, YouTube", Group.TOOLS),
        Known("text-tools", "Text Tools", "📝", "Editors, fonts, translators", Group.TOOLS),
        Known("gaming-tools", "Gaming Tools", "👾", "Launchers, optimization, multiplayer", Group.TOOLS),
        Known("image-tools", "Image Tools", "📷", "Editors, generators, compression", Group.TOOLS),
        Known("video-tools", "Video Tools", "📼", "Players, editors, live streaming", Group.TOOLS),
        Known("developer-tools", "Developer Tools", "👨‍💻", "Git, hosting, app development", Group.TOOLS),
        Known("unsafe", "Unsafe Sites", "⚠️", "Sites and software to avoid", Group.MORE),
        Known(GRADING, "Stream Site Grading", "🏅", "How the streaming sites score", Group.MORE, ""),
        Known("storage", "Storage", "📦", "Sections too big for their own page", Group.MORE),
        Known("other/FAQ", "FAQ", "❓", "About FMHY itself", Group.MORE),
        Known("other/backups", "Backups", "🔒", "Mirrors of FMHY if it goes down", Group.MORE),
        Known("other/contributing", "Contributing", "✏️", "How to suggest changes", Group.MORE),
        Known("other/selfhosting", "Self-hosting", "🖥️", "Run your own copy of FMHY", Group.MORE),
    )
    private val byId = known.associateBy { it.id }
    /** Pages made for the website only, which have nothing to read in them. */
    private val skipped = setOf("index", "sandbox", "startpage", "feedback", "posts", "posts/changelog-sites")

    /** The id of a file in the docs folder, or null when the app has no use for it. */
    fun idOf(path: String): String? {
        val id = path.removeSuffix(".md")
        if (id == path || id in skipped) return null
        return id.takeIf { it in byId || '/' !in it || it.startsWith("posts/") }
    }

    fun page(id: String, text: String): Page {
        val k = byId[id]
        val post = id.startsWith("posts/")
        val d = Markdown.parse(text, prose = post || id == "beginners-guide" || id == GRADING || id == "other/FAQ")
        val title = k?.title ?: d.title ?: id.substringAfterLast('/').split('-').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) }
        return Page(id, title, k?.emoji ?: if (post) "📰" else "📄", k?.blurb.orEmpty(), k?.group ?: if (post) Group.POSTS else Group.MORE, d.date, d.sections)
    }

    fun hidden(text: String) = Page(HIDDEN, "Adult", "🔞", "Your private list", Group.HIDDEN, null, Markdown.parse(text).sections)

    private val reddit = mapOf(
        "adblock-vpn-privacy" to "privacy", "android" to "mobile", "games" to "gaming", "download" to "downloading", "torrent" to "torrenting", "edu" to "educational",
        "social-media" to "social-media-tools", "game-tools" to "gaming-tools", "linux" to "linux-macos", "non-eng" to "non-english", "dev-tools" to "developer-tools",
        "audio-tools" to "audio", "img-tools" to "image-tools",
        // The names used by GitHub's wiki and by older fmhy.net addresses.
        "adblock" to "privacy", "artificial-intelligence" to "ai", "streaming" to "video", "music" to "audio", "stream-site-grading" to GRADING,
        "adblockvpnguide" to "privacy", "videopiracyguide" to "video", "audiopiracyguide" to "audio", "gamingpiracyguide" to "gaming", "readingpiracyguide" to "reading",
        "downloadpiracyguide" to "downloading", "torrentpiracyguide" to "torrenting", "edupiracyguide" to "educational", "android-iosguide" to "mobile", "linuxguide" to "linux-macos",
        "miscguide" to "misc", "faq" to "other/FAQ", "backups" to "other/backups", "contributing" to "other/contributing", "selfhosting" to "other/selfhosting",
    )
    private val wikis = listOf("reddit.com/r/freemediaheckyeah/wiki/", "github.com/fmhy/fmhy/wiki/", "fmhy.net/")
    private val code = Regex("""[.%](?:25)?([0-9A-Fa-f]{2})""")

    /** The page and heading an address points to, when it is part of FMHY. */
    fun target(url: String): Pair<String, String>? {
        val bare = url.substringAfter("://").removePrefix("www.").removePrefix("old.")
        val wiki = wikis.firstOrNull { bare.startsWith(it, true) } ?: return null
        val path = bare.drop(wiki.length)
        val name = path.substringBefore('#').substringBefore('?').trim('/').lowercase()
        val id = reddit[name] ?: reddit[name.removePrefix("other/")] ?: name
        if (id.isEmpty()) return null
        val anchor = path.substringAfter('#', "").removePrefix("wiki_").replace(".26amp.3B", "").replace(code, "")
        return id to anchorOf(anchor)
    }
}

class Hit(val page: Page, val section: Int, val entry: Entry)

/** Everything on show. The hidden list is only in here while it's switched on, so nothing else has to check for it. */
class World(pages: List<Page>) {
    val pages = pages.filter { it.group != Group.POSTS }
    val posts = pages.filter { it.group == Group.POSTS }.sortedByDescending { it.date.orEmpty() }
    private val byId = pages.associateBy { it.id }
    private val index: List<Row> = this.pages.flatMap { p ->
        p.sections.flatMapIndexed { i, s ->
            val place = "${p.title} ${s.title}".lowercase()
            s.entries.map { e -> Row(Hit(p, i, e), e.title.lowercase(), (e.note + " " + e.links.joinToString(" ") { it.label } + " " + host(e.url)).lowercase(), place) }
        }
    }
    val entries get() = index.size
    private val byKey by lazy { index.groupBy { it.hit.entry.key } }

    private class Row(val hit: Hit, val title: String, val more: String, val place: String)

    fun page(id: String) = byId[id]

    fun find(pageId: String, key: String): Hit? = byKey[key]?.let { rows -> (rows.firstOrNull { it.hit.page.id == pageId } ?: rows.first()).hit }

    /** Where an address leads inside the app: a page, and the number of the section or -1 for all of it. */
    fun resolve(url: String): Pair<Page, Int>? {
        val (id, anchor) = Pages.target(url) ?: return null
        val page = byId[id] ?: return null
        if (anchor.isEmpty()) return page to -1
        fun nth(a: String, n: Int) = page.sections.withIndex().filter { it.value.anchor == a }.let { it.getOrNull(n) ?: it.lastOrNull() }?.index
        // A number at the end can stand for the second heading of the same name.
        val at = nth(anchor, 0) ?: nth(anchor.dropLastWhile(Char::isDigit), 1)
        return page to (at ?: -1)
    }

    fun search(query: String, starred: Boolean, pageId: String? = null, limit: Int = 300): List<Hit> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        val whole = words.joinToString(" ")
        return index.asSequence().filter { (pageId == null || it.hit.page.id == pageId) && (!starred || it.hit.entry.mark.starred) }.mapNotNull { r ->
            var score = 0
            for (w in words) {
                score += when {
                    r.title.startsWith(w) -> 40
                    " $w" in r.title -> 30
                    w in r.title -> 20
                    w in r.place -> 10
                    w in r.more -> 6
                    else -> return@mapNotNull null
                }
            }
            if (r.title == whole) score += 100 else if (r.title.startsWith(whole)) score += 30
            score += when (r.hit.entry.mark) { Mark.SUPER -> 9; Mark.STAR -> 7; Mark.INDEX -> 3; else -> 0 }
            score to r.hit
        }.sortedByDescending { it.first }.map { it.second }.distinctBy { it.page.id to it.entry.key }.take(limit).toList()
    }

    /** Headings that match, to jump straight to a whole section. */
    fun sections(query: String, pageId: String? = null, limit: Int = 6): List<Pair<Page, Int>> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return pages.filter { pageId == null || it.id == pageId }.flatMap { p -> p.sections.indices.map { p to it } }
            .filter { (p, i) -> val t = p.sections[i].title.lowercase(); t.isNotEmpty() && words.all { it in t } }
            .sortedBy { (p, i) -> p.sections[i].title.length }.take(limit)
    }

    private fun words(q: String) = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
}

/** The site an address belongs to, without "www". */
fun host(url: String?): String = url?.substringAfter("://", "")?.substringBefore('/')?.substringBefore('?')?.substringBefore('#')?.removePrefix("www.").orEmpty()
