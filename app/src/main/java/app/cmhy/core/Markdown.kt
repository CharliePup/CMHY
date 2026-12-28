package app.cmhy.core

/** The symbol FMHY puts in front of an entry. */
enum class Mark(val symbol: String, val meaning: String) {
    SUPER("🌟", "Top pick"), STAR("⭐", "Recommended"), INDEX("🌐", "Index of other sites"), LINK("↪️", "Another section"), TIP("💡", "Tip"), NONE("", ""),
    ;
    val starred get() = this == SUPER || this == STAR
}

data class Span(val text: String, val url: String? = null, val bold: Boolean = false)

data class Link(val label: String, val url: String)

sealed interface Item { val spans: List<Span> }

/** One site or tool: a name, usually a main link, a description, and further links. */
class Entry(val mark: Mark, override val spans: List<Span>) : Item {
    val title: String
    val url: String?
    val note: String
    val links: List<Link>
    /** Stays the same while the entry is edited, unless its main link changes. */
    val key: String

    init {
        val list = spans.dropWhile { it.text.isBlank() }
        val first = list.firstOrNull() ?: Span("")
        val rest: List<Span>
        if (first.url != null || first.bold) {
            title = first.text.trim()
            url = first.url
            rest = list.drop(1)
        } else {
            // Plain text such as "Some site - Caught with malware".
            val cut = first.text.indexOf(" - ")
            title = (if (cut > 0) first.text.take(cut) else first.text).trim()
            url = null
            rest = (if (cut > 0) listOf(Span(first.text.drop(cut))) else emptyList()) + list.drop(1)
        }
        links = label(rest, title)
        note = describe(rest)
        key = url ?: links.firstOrNull()?.let { "$title ${it.url}" } ?: title
    }

    private companion object {
        /** Links named just "2" or "3" are further addresses of the link before them. */
        fun label(rest: List<Span>, title: String): List<Link> {
            var last: String? = null
            return rest.mapNotNull { s ->
                val url = s.url ?: return@mapNotNull null
                val t = s.text.trim()
                if (t.length <= 2 && t.all(Char::isDigit)) Link(if (last == null) "Mirror $t" else "$last $t", url)
                else { last = t; Link(t.ifEmpty { title }, url) }
            }
        }

        private val opens = Regex("""(^|[/,|+:(&-]|\bor|\band)\s*$""")
        private val closes = Regex("""^\s*($|[/,|+)&.-]|or\b|and\b)""")
        private val edges = Regex("""^(\s|[/,|+&-]|(or|and)\b(?=\s*($|[/,-])))+|(\s|[/,|+&-]|\s(or|and)(?=\s*$))+$""")

        /** The words around the links. A link in the middle of a sentence keeps its name there. */
        fun describe(rest: List<Span>): String {
            val parts = ArrayList<StringBuilder>().apply { add(StringBuilder()) }
            rest.forEachIndexed { i, s ->
                if (s.url == null) parts.last().append(s.text)
                else {
                    val before = rest.getOrNull(i - 1)?.takeIf { it.url == null }?.text.orEmpty()
                    val after = rest.getOrNull(i + 1)?.takeIf { it.url == null }?.text.orEmpty()
                    if (opens.containsMatchIn(before) || closes.containsMatchIn(after) && before.isBlank()) parts += StringBuilder()
                    else parts.last().append(s.text)
                }
            }
            return parts.map { p -> trim(p.toString()) }.filter { it.isNotEmpty() }.joinToString(" / ").replace(Regex("\\s+"), " ")
        }

        private fun trim(s: String): String {
            var t = s.trim()
            while (true) {
                val n = t.replace(edges, "").trim()
                if (n == t) return if (t == "or" || t == "and" || t.none(Char::isLetterOrDigit)) "" else t
                t = n
            }
        }
    }
}

enum class Kind { TEXT, BULLET, NOTE, WARNING, QUESTION }

class Prose(val kind: Kind, override val spans: List<Span>) : Item {
    val text get() = spans.joinToString("") { it.text }
}

/** [level] is 1 for a main heading and 2 for one below it. [anchor] is what links to the heading use. */
class Section(val title: String, val level: Int, val items: List<Item>) {
    val anchor = anchorOf(title)
    val entries get() = items.filterIsInstance<Entry>()
}

class Document(val title: String?, val date: String?, val sections: List<Section>)

/** Headings and links to them are written in several ways, so only letters and digits are compared. */
fun anchorOf(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).lowercase().filter(Char::isLetterOrDigit)

object Markdown {
    private val heading = Regex("""^(#{1,6})\s+(.*)$""")
    private val rule = Regex("""^\s*(\*{3,}|-{3,}|_{3,})\s*$""")
    private val bullet = Regex("""^\s*(?:[*+-]|\d+\.)\s+(.*)$""")
    private val callout = Regex("""^!!!\s*(\w+)\s*(.*)$""")
    private val note = Regex("""^\*\*(Note|Warning)\*\*\s*-\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val named = Regex("""^[^.\[]{1,70} - .+""")
    private val skipped = Regex("""Back to Wiki Index|^\[TOC|^\*\*Table of Contents\*\*|^#+\s*Table of Contents|^\*\*\[\^ Back to Top""")
    private val invisible = Regex("[\u200B\u2060\uFEFF\u00AD]")

    fun parse(source: String, prose: Boolean = false): Document {
        var lines = source.replace("\r", "").replace(invisible, "").lines()
        var title: String? = null
        var date: String? = null
        if (lines.firstOrNull()?.trim() == "---") {
            val end = lines.drop(1).indexOfFirst { it.trim() == "---" }
            if (end >= 0) {
                val head = lines.subList(1, end + 1)
                fun field(k: String) = head.firstOrNull { it.startsWith("$k:") }?.substringAfter(':')?.trim()?.trim('"', '\'')?.ifEmpty { null }
                title = field("title")
                date = field("date")
                lines = lines.drop(end + 2)
            }
        }
        class Draft(val title: String, val depth: Int) { val items = ArrayList<Item>() }
        val drafts = arrayListOf(Draft("", 1))
        val para = ArrayList<String>()
        var box: Kind? = null
        var script = false
        var contents = false
        fun flush() {
            if (para.isEmpty()) return
            val text = para.joinToString(" ")
            para.clear()
            drafts.last().items += if (prose || box != null) listOf(Prose(box ?: Kind.TEXT, spans(text))) else paragraph(text)
        }
        for (raw in lines) {
            val line = raw.trim()
            if (script) { if ("</script>" in line) script = false; continue }
            if (line.startsWith("<script")) { script = "</script>" !in line; continue }
            val h = heading.find(line)
            if (h != null || rule.matches(line)) contents = false
            if (skipped.containsMatchIn(line)) { flush(); if ("Table of Contents" in line) contents = true; continue }
            if (contents) continue
            val b = bullet.find(raw)
            val c = callout.find(line)
            when {
                line.isEmpty() || rule.matches(line) -> flush()
                h != null -> { flush(); drafts += Draft(plain(h.groupValues[2]).trim(' ', '►', '▷', '#', '*', ':'), h.groupValues[1].length) }
                line.startsWith(":::") -> {
                    flush()
                    val kind = line.drop(3).trim().lowercase()
                    box = when { kind.isEmpty() -> null; kind.startsWith("warn") || kind.startsWith("danger") -> Kind.WARNING; else -> Kind.NOTE }
                }
                c != null -> { flush(); drafts.last().items += Prose(if (c.groupValues[1].startsWith("w", true) || c.groupValues[1].startsWith("d", true)) Kind.WARNING else Kind.NOTE, spans(c.groupValues[2])) }
                line.startsWith("> ") -> { flush(); drafts.last().items += Prose(Kind.QUESTION, spans(line.drop(2))) }
                line.startsWith("<") && line.getOrNull(1)?.let { it.isLetter() || it == '/' } == true && !line.startsWith("<http") -> flush()
                b != null -> { flush(); drafts.last().items += listItem(b.groupValues[1], prose) }
                line.startsWith("[* ") -> { flush(); drafts.last().items += listItem(line.drop(3), prose) }
                else -> { val n = note.find(line); if (n != null) { flush(); drafts.last().items += noted(n) } else para += line }
            }
        }
        flush()
        val used = drafts.filter { it.title.isNotEmpty() || it.items.isNotEmpty() }
        val top = used.filter { it.title.isNotEmpty() }.minOfOrNull { it.depth } ?: 1
        return Document(title, date, used.map { Section(it.title, if (it.title.isEmpty() || it.depth == top) 1 else 2, it.items) })
    }

    private fun noted(n: MatchResult) = Prose(if (n.groupValues[1].equals("warning", true)) Kind.WARNING else Kind.NOTE, spans(n.groupValues[2]))

    private fun listItem(source: String, prose: Boolean): Item {
        val text = source.removePrefix("* ").trim()
        note.find(text)?.let { return noted(it) }
        if (prose) return Prose(Kind.BULLET, spans(text))
        val mark = Mark.entries.firstOrNull { it != Mark.NONE && text.startsWith(it.symbol.removeSuffix("\uFE0F")) } ?: Mark.NONE
        val body = if (mark == Mark.NONE) text else text.removePrefix(mark.symbol.removeSuffix("\uFE0F")).trimStart('\uFE0F', ' ')
        val spans = spans(body)
        if (mark == Mark.TIP) return Prose(Kind.NOTE, spans)
        val first = spans.firstOrNull { it.text.isNotBlank() }
        return if (mark != Mark.NONE || first?.url != null || first?.bold == true || named.matches(body)) Entry(mark, spans) else Prose(Kind.BULLET, spans)
    }

    /** The Storage page packs many links into one paragraph. Each one becomes its own entry. */
    private fun paragraph(text: String): List<Item> {
        val all = spans(text)
        if (all.firstOrNull()?.url == null || all.count { it.url != null } < 2) return listOf(Prose(Kind.TEXT, all))
        val words = all.filter { it.url == null }.joinToString("") { it.text }.filter(Char::isLetter)
        if (words.length > 60) return listOf(Prose(Kind.TEXT, all))
        val comma = all.any { it.url == null && it.text.trim() == "," }
        val out = arrayListOf(ArrayList<Span>())
        for (s in all) {
            if (s.url == null && s.text.trim() == (if (comma) "," else "/")) out += ArrayList<Span>() else out.last() += s
        }
        return out.filter { it.isNotEmpty() }.map { Entry(Mark.NONE, it) }
    }

    fun plain(s: String) = spans(s).joinToString("") { it.text }

    fun spans(s: String): List<Span> {
        val out = ArrayList<Span>()
        val buf = StringBuilder()
        var bold = false
        fun push() { if (buf.isNotEmpty()) out += Span(buf.toString(), null, bold); buf.clear() }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && !s[i + 1].isLetterOrDigit() -> { buf.append(s[i + 1]); i += 2 }
                c == '*' -> {
                    var n = i
                    while (n < s.length && s[n] == '*') n++
                    if (n - i >= 2) { push(); bold = !bold }
                    else if (s.getOrElse(i - 1) { ' ' } == ' ' && s.getOrElse(n) { ' ' } == ' ') buf.append('*')
                    i = n
                }
                c == '`' -> {
                    val end = s.indexOf('`', i + 1)
                    if (end < 0) { buf.append(c); i++ } else { buf.append(s, i + 1, end); i = end + 1 }
                }
                c == '[' || c == '!' && s.getOrNull(i + 1) == '[' -> {
                    val open = if (c == '!') i + 1 else i
                    val close = match(s, open, '[', ']')
                    val end = if (close > 0 && s.getOrNull(close + 1) == '(') match(s, close + 1, '(', ')') else -1
                    if (end > 0) {
                        push()
                        val url = s.substring(close + 2, end).trim().substringBefore(" \"").trim('<', '>', ' ')
                        val label = spans(s.substring(open + 1, close)).joinToString("") { it.text }
                        out += Span(label, absolute(url), bold)
                        i = end + 1
                    } else { buf.append(c); i++ }
                }
                c == '<' && (s.getOrNull(i + 1)?.isLetter() == true || s.getOrNull(i + 1) == '/') && s.indexOf('>', i) > 0 -> {
                    val end = s.indexOf('>', i)
                    val inside = s.substring(i + 1, end)
                    if ("://" in inside && ' ' !in inside) { push(); out += Span(inside, inside, bold) }
                    i = end + 1
                }
                c == 'h' && (s.startsWith("https://", i) || s.startsWith("http://", i)) -> {
                    var end = i
                    while (end < s.length && !s[end].isWhitespace() && s[end] !in "*)<>\"") end++
                    while (s[end - 1] in ".,;:") end--
                    push()
                    out += Span(s.substring(i, end), s.substring(i, end), bold)
                    i = end
                }
                c == '&' -> {
                    val e = entities.entries.firstOrNull { s.startsWith(it.key, i) }
                    if (e != null) { buf.append(e.value); i += e.key.length } else { buf.append(c); i++ }
                }
                else -> { buf.append(c); i++ }
            }
        }
        push()
        return out
    }

    private val entities = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&nbsp;" to " ", "&quot;" to "\"", "&#39;" to "'")

    private fun absolute(url: String) = if (url.startsWith("/")) "https://fmhy.net$url" else url

    /** The index of the bracket that closes the one at [from], or -1. */
    private fun match(s: String, from: Int, open: Char, close: Char): Int {
        var depth = 0
        var i = from
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                open -> depth++
                close -> if (--depth == 0) return i
            }
            i++
        }
        return -1
    }
}
