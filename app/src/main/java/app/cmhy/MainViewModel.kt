package app.cmhy

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.cmhy.core.Hit
import app.cmhy.core.Page
import app.cmhy.core.Pages
import app.cmhy.core.Release
import app.cmhy.core.World
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String) { BROWSE("Browse"), SEARCH("Search"), SAVED("Saved") }

sealed interface Screen {
    /** A page's headings, or all of its text for guides and posts. */
    data class Contents(val page: String) : Screen
    /** What's under one heading. */
    data class Part(val page: String, val section: Int) : Screen
    data object News : Screen
    data object Settings : Screen
    /** Opened by tapping the logo in Settings five times. */
    data object Hidden : Screen
}

data class Ui(
    val tab: Tab = Tab.BROWSE,
    val stack: List<Screen> = emptyList(),
    val query: String = "",
    val starred: Boolean = false,
    /** The page being searched, or null for all of them. */
    val scope: String? = null,
    val hits: List<Hit> = emptyList(),
    val headings: List<Pair<Page, Int>> = emptyList(),
    val fetching: Boolean = false,
    val hiddenError: String? = null,
    val failed: String? = null,
    val message: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = app.cmhy.store
    val prefs = app.cmhy.prefs
    val world = store.world
    val saved = store.saved
    val progress = store.progress
    val ui = MutableStateFlow(Ui())
    val hasHidden get() = store.hasHidden
    private var searching: Job? = null
    private var updating: Job? = null

    init {
        viewModelScope.launch { world.collect { if (it != null) settle(it) } }
    }

    /** Runs when the app comes to the front. */
    fun arrive() {
        viewModelScope.launch {
            store.load()
            val now = System.currentTimeMillis()
            if (now - prefs.checked > 6 * 3600_000L) update(manual = false)
            if (prefs.hiddenOn && prefs.pasteLink.isNotEmpty() && now - prefs.pasteChecked > 24 * 3600_000L) {
                // The copy on the phone still works, so a failure isn't worth a message.
                try { store.fetchHidden(prefs.pasteLink, prefs.pastePassword) } catch (e: IOException) { }
            }
        }
        checkForUpdate(manual = false)
    }

    /** Leaves pages that are no longer there, and refreshes the search. */
    private fun settle(w: World) {
        ui.update { u ->
            u.copy(
                stack = u.stack.filter { s -> when (s) { is Screen.Contents -> w.page(s.page) != null; is Screen.Part -> (w.page(s.page)?.sections?.size ?: 0) > s.section; else -> true } },
                scope = u.scope?.takeIf { w.page(it) != null },
                hits = emptyList(), headings = emptyList(),
            )
        }
        search(0)
    }

    fun update(manual: Boolean) {
        if (updating?.isActive == true) return
        updating = viewModelScope.launch {
            ui.update { it.copy(failed = null) }
            try {
                val n = store.update()
                if (manual) say(if (n == 0) "Everything is already up to date" else if (n == 1) "1 page updated" else "$n pages updated")
            } catch (e: IOException) {
                val why = if (e.javaClass == IOException::class.java) e.message.orEmpty() else "Can't reach GitHub. Check your connection."
                if (world.value?.pages.isNullOrEmpty()) ui.update { it.copy(failed = why) } else if (manual) say(why)
            }
        }
    }

    // Moving around

    fun tab(t: Tab) = ui.update { it.copy(tab = t, stack = emptyList()) }
    fun open(s: Screen) = ui.update { if (it.stack.lastOrNull() == s) it else it.copy(stack = it.stack + s) }
    fun back() = ui.update { it.copy(stack = it.stack.dropLast(1), hiddenError = null) }
    fun say(text: String?) = ui.update { it.copy(message = text) }

    fun open(p: Page, section: Int = -1) = open(if (section < 0 || p.reading) Screen.Contents(p.id) else Screen.Part(p.id, section))

    /** Opens links between FMHY's pages in the app. Returns false when it's an outside link. */
    fun follow(url: String): Boolean {
        val (page, section) = world.value?.resolve(url) ?: return false
        open(page, section)
        return true
    }

    // Search

    fun query(q: String) { ui.update { it.copy(query = q) }; search(120) }
    fun starred(on: Boolean) { ui.update { it.copy(starred = on) }; search(0) }
    fun scope(id: String?) { ui.update { it.copy(scope = id) }; search(0) }
    fun searchIn(id: String) { ui.update { it.copy(scope = id, tab = Tab.SEARCH, stack = emptyList()) }; search(0) }

    private fun search(wait: Long) {
        searching?.cancel()
        searching = viewModelScope.launch {
            delay(wait)
            val u = ui.value
            val w = world.value ?: return@launch
            val (hits, headings) = withContext(Dispatchers.Default) { w.search(u.query, u.starred, u.scope) to w.sections(u.query, u.scope) }
            ui.update { it.copy(hits = hits, headings = headings) }
        }
    }

    // Bookmarks

    fun toggle(hit: Hit) { viewModelScope.launch { store.toggle(hit) } }
    fun unsave(key: String) { viewModelScope.launch { store.unsave(key) } }

    // The hidden list

    fun showHidden(on: Boolean) { viewModelScope.launch { store.showHidden(on) } }

    fun fetchHidden(link: String, password: String) = hidden { store.fetchHidden(link, password) }
    fun pasteHidden(text: String) = hidden { store.putHidden(text) }

    private fun hidden(work: suspend () -> Unit) {
        if (ui.value.fetching) return
        viewModelScope.launch {
            ui.update { it.copy(fetching = true, hiddenError = null) }
            val error = try {
                work()
                store.showHidden(true)
                null
            } catch (e: IOException) {
                if (e.javaClass.name.startsWith("java") && e.javaClass != IOException::class.java || e.message.isNullOrBlank()) "Can't reach the paste site. Check your connection." else e.message
            }
            ui.update { it.copy(fetching = false, hiddenError = error) }
        }
    }

    fun forgetHidden() { viewModelScope.launch { store.forgetHidden() } }

    fun shown(s: Saved) = s.page != Pages.HIDDEN || world.value?.page(Pages.HIDDEN) != null

    /** Signs out of every site opened in the browser and empties its cache. */
    fun clearBrowser() {
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        WebView(getApplication<Application>()).apply { clearCache(true); destroy() }
        say("Cookies and site data cleared")
    }

    // App updates

    fun checkForUpdate(manual: Boolean) { viewModelScope.launch { Updater.check(getApplication(), manual) } }
    fun installUpdate(release: Release) { viewModelScope.launch { Updater.install(getApplication(), release) } }
}
