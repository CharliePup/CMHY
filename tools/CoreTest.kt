import app.cmhy.core.*
import java.io.File

/** Arguments: FMHY's docs folder, the grading page, a paste as JSON, its link, and files with its password and its text. */
fun main(a: Array<String>) {
    var bad = 0
    fun ok(b: Boolean, what: String) { println((if (b) "ok   " else "FAIL ") + what); if (!b) bad++ }
    val docs = File(a[0])
    val pages = docs.walk().filter { it.name.endsWith(".md") && "/." !in it.path }.mapNotNull { f -> Pages.idOf(f.relativeTo(docs).path)?.let { Pages.page(it, f.readText()) } }.toList() + Pages.page(Pages.GRADING, File(a[1]).readText())
    val w = World(pages)
    println("${w.pages.size} pages, ${w.posts.size} posts, ${w.entries} entries")
    w.pages.forEach { p -> println("  ${p.id}: ${p.sections.size} sections, ${p.count} entries, ${p.sections.sumOf { it.items.size } - p.count} other") }
    ok(Pages.known.all { w.page(it.id) != null }, "every known page exists: " + Pages.known.filter { w.page(it.id) == null }.map { it.id })
    // No link in the files may get lost.
    val link = Regex("""\]\((https?://[^\s)]+)""")
    docs.listFiles()!!.filter { it.name.endsWith(".md") }.forEach { f ->
        val p = Pages.idOf(f.name)?.let(w::page) ?: return@forEach
        val shown = p.sections.flatMap { s -> s.items.flatMap { i -> i.spans.mapNotNull { it.url } } }.toSet()
        val lost = f.readLines().filter { "Back to Wiki Index" !in it && !it.startsWith("#") }.flatMap { l -> link.findAll(l).map { it.groupValues[1] } }.filter { u -> shown.none { it.startsWith(u) } }
        if (lost.isNotEmpty()) { ok(false, "${f.name} keeps every link, lost ${lost.size}: ${lost.take(3)}") }
        val e = p.sections.flatMap { it.entries }
        e.filter { x -> x.links.size + (if (x.url != null) 1 else 0) != x.spans.count { it.url != null } }.forEach { ok(false, "links of ${it.title}") }
        e.filter { it.title.isBlank() }.forEach { ok(false, "empty title in ${p.id}: ${it.spans}") }
    }
    val inner = w.pages.flatMap { p -> p.sections.flatMap { s -> s.items.flatMap { i -> i.spans.mapNotNull { it.url } } } }.filter { Pages.target(it) != null }.distinct()
    val none = inner.filter { w.resolve(it) == null }
    val loose = inner.filter { u -> Pages.target(u)!!.second.isNotEmpty() && w.resolve(u)?.second == -1 }
    println("inner links: ${inner.size}; no page: ${none.size} $none"); println("no heading: ${loose.size} ${loose.take(40)}")
    listOf("ublock origin", "steamunlocked", "vpn", "epub", "jellyfin").forEach { q ->
        val t = System.nanoTime(); val r = w.search(q, false); val ms = (System.nanoTime() - t) / 1_000_000
        println("search $q (${r.size}, $ms ms): " + r.take(4).joinToString { "${it.entry.title} [${it.page.id}]" }); ok(r.isNotEmpty(), "finds $q")
    }
    ok(w.search("vpn", true).all { it.entry.mark.starred }, "starred only")
    val all = w.pages.flatMap { p -> p.sections.flatMap { it.entries } }
    all.filterIndexed { i, _ -> i % 611 == 0 }.forEach { println("  ${it.mark.symbol} ${it.title} | ${it.note} | ${it.links.joinToString { l -> l.label }}") }
    val odd = all.filter { Regex("""^[,/-]|[,/-]$|\bor$|  |\*\*|\[|\]\(""").containsMatchIn(it.note) }
    println("odd notes: ${odd.size}"); odd.take(25).forEach { println("  ? ${it.title} | ${it.note}") }

    val paste = Paste.link(a[3])!!
    ok(paste.decrypt(File(a[2]).readText(), File(a[4]).readText()) == File(a[5]).readText(), "opens a paste made by another PrivateBin client")
    ok(try { paste.decrypt(File(a[2]).readText(), "wrong"); false } catch (e: WrongPasswordException) { true }, "refuses a wrong password")
    ok(Paste.link("https://example.com/") == null && Paste.link("https://paste.example//?0123456789abcdef#5obm") != null, "tells paste links apart")
    val list = "# Table of Contents\n\n[A/B](#user-content-a)\n* [One](#user-content-one)\n\n***\n\n## A / B\n\n### One\n\n* ⭐ **[Zebra](https://zebra.test/)**, [2](https://z2.test) - Stripes / [Discord](https://d.test)\n"
    val h = Pages.hidden(list)
    ok(h.sections.map { it.title to it.level } == listOf("A / B" to 1, "One" to 2) && h.count == 1, "reads the hidden list's layout")
    val z = h.sections[1].entries[0]
    ok(z.title == "Zebra" && z.note == "Stripes" && z.links.map { it.label } == listOf("Mirror 2", "Discord") && z.mark == Mark.STAR, "reads an entry: ${z.title} ${z.note} ${z.links}")
    ok(w.search("zebra stripes", false).none { it.page.id == Pages.HIDDEN } && World(pages + h).search("zebra", false).first().page.id == Pages.HIDDEN, "hidden entries are only found when they're on")
    ok(w.find(Pages.HIDDEN, z.key) == null, "hidden saves don't resolve when it's off")
    println(if (bad == 0) "ALL GOOD" else "$bad FAILED")
}
