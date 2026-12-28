package app.cmhy

import android.content.Context
import app.cmhy.core.Fmhy
import app.cmhy.core.Hit
import app.cmhy.core.Mark
import app.cmhy.core.Page
import app.cmhy.core.Pages
import app.cmhy.core.Paste
import app.cmhy.core.World
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** A bookmark. It keeps its own copy of the entry, so it survives when FMHY removes the site. */
data class Saved(val page: String, val section: String, val key: String, val mark: String, val title: String, val url: String?, val note: String)

/** Downloaded pages, bookmarks and the hidden list, kept as files. */
class Store(context: Context, private val prefs: Prefs) {
    private val pagesDir = File(context.filesDir, "pages").apply { mkdirs() }
    private val savedFile = File(context.filesDir, "saved.json")
    private val hiddenFile = File(context.filesDir, "hidden.md")
    private val gson = Gson()
    private val lock = Mutex()
    private var pages: Map<String, Page> = emptyMap()
    private var hidden: Page? = null

    val world = MutableStateFlow<World?>(null)
    val saved = MutableStateFlow<List<Saved>>(emptyList())
    /** How much of an update is done, from 0 to 1, or null when none is running. */
    val progress = MutableStateFlow<Float?>(null)

    suspend fun load() = lock.withLock { withContext(Dispatchers.IO) {
        if (world.value != null) return@withContext
        saved.value = try {
            if (savedFile.exists()) gson.fromJson<List<Saved>>(savedFile.readText(), object : TypeToken<List<Saved>>() {}.type).orEmpty() else emptyList()
        } catch (e: JsonParseException) { emptyList() }
        pages = coroutineScope { pagesDir.listFiles().orEmpty().filter { it.name.endsWith(".md") }.map { f -> async(Dispatchers.Default) { idOf(f).let { it to Pages.page(it, f.readText()) } } }.awaitAll().toMap() }
        if (hiddenFile.exists()) hidden = Pages.hidden(hiddenFile.readText())
        show()
    } }

    private suspend fun show() = withContext(Dispatchers.Default) { world.value = World(pages.values + listOfNotNull(hidden.takeIf { prefs.hiddenOn })) }

    // A page's id can hold a slash, which a file name can't.
    private fun file(id: String) = File(pagesDir, id.replace("/", "__") + ".md")
    private fun idOf(f: File) = f.name.removeSuffix(".md").replace("__", "/")

    /** Downloads the pages that changed. Returns how many did. */
    suspend fun update(): Int = withContext(Dispatchers.IO) {
        progress.value = 0f
        try {
            val now = Fmhy.list()
            val changed = now.filter { (id, sha) -> file(id).let { !it.exists() || Fmhy.fingerprint(it.readBytes()) != sha } }.keys + Pages.GRADING
            var done = 0
            val gate = Semaphore(6)
            val got = coroutineScope { changed.map { id -> async {
                gate.withPermit {
                    // One page that won't load shouldn't cost the rest.
                    val data = try { Fmhy.page(id) } catch (e: IOException) { null }
                    synchronized(gate) { done++; progress.value = done.toFloat() / changed.size }
                    // Nothing to do when the file is the same, unless it was written but never read.
                    if (data == null || id in pages && file(id).let { it.exists() && it.readBytes().contentEquals(data) }) null
                    else { write(file(id), data); id to Pages.page(id, data.decodeToString()) }
                }
            } }.awaitAll() }
            val fresh = got.filterNotNull()
            if (pages.isEmpty() && fresh.isEmpty()) throw IOException("FMHY's pages couldn't be downloaded")
            val gone = pages.keys.filter { it !in now && it != Pages.GRADING }
            gone.forEach { file(it).delete() }
            // Only held here, so the hidden list can be switched while pages are downloading.
            lock.withLock {
                pages = pages - gone.toSet() + fresh
                if (fresh.isNotEmpty() || gone.isNotEmpty()) show()
            }
            // Missing pages are tried again next time.
            if (now.keys.all { it in pages }) prefs.checked = System.currentTimeMillis()
            fresh.size + gone.size
        } finally {
            progress.value = null
        }
    }

    // The hidden list

    val hasHidden get() = hidden != null

    suspend fun showHidden(on: Boolean) = lock.withLock { prefs.hiddenOn = on; show() }

    suspend fun fetchHidden(link: String, password: String) {
        val text = withContext(Dispatchers.IO) { (Paste.link(link) ?: throw IOException("That isn't a full paste link. It needs the part after the # too.")).read(password) }
        putHidden(text)
        prefs.pasteLink = link.trim()
        prefs.pastePassword = password
    }

    /** Takes the list itself, for when the paste site can't be reached from the app. */
    suspend fun putHidden(text: String) = lock.withLock { withContext(Dispatchers.IO) {
        val page = Pages.hidden(text)
        if (page.count == 0) throw IOException("There are no links in that text")
        write(hiddenFile, text.toByteArray())
        hidden = page
        prefs.pasteChecked = System.currentTimeMillis()
        show()
    } }

    suspend fun forgetHidden() {
        lock.withLock { withContext(Dispatchers.IO) {
            hiddenFile.delete()
            hidden = null
            prefs.hiddenOn = false
            prefs.pasteLink = ""
            prefs.pastePassword = ""
            prefs.pasteChecked = 0
            show()
        } }
        keep(saved.value.filter { it.page != Pages.HIDDEN })
    }

    // Bookmarks

    suspend fun toggle(hit: Hit) {
        val e = hit.entry
        val list = saved.value
        if (list.any { it.key == e.key }) keep(list.filter { it.key != e.key })
        else keep(listOf(Saved(hit.page.id, hit.page.sections[hit.section].title, e.key, e.mark.name, e.title, e.url, e.note)) + list)
    }

    suspend fun unsave(key: String) = keep(saved.value.filter { it.key != key })

    private suspend fun keep(list: List<Saved>) {
        saved.value = list
        withContext(Dispatchers.IO) { synchronized(savedFile) { write(savedFile, gson.toJson(saved.value).toByteArray()) } }
    }

    private fun write(to: File, data: ByteArray) {
        val part = File(to.path + ".part")
        part.writeBytes(data)
        if (!part.renameTo(to)) throw IOException("Couldn't save to the phone's storage")
    }
}

fun markOf(name: String) = Mark.entries.firstOrNull { it.name == name } ?: Mark.NONE
