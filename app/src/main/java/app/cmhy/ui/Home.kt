package app.cmhy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cmhy.*
import app.cmhy.core.*

@Composable
fun App(vm: MainViewModel, browse: (String) -> Unit, copy: (String) -> Unit, copied: () -> String) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val world by vm.world.collectAsStateWithLifecycle()
    val links = remember { Links(browse, copy) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(ui.message) {
        val text = ui.message ?: return@LaunchedEffect
        snack.showSnackbar(text)
        vm.say(null)
    }
    BackHandler(enabled = ui.stack.isNotEmpty() || ui.tab != Tab.BROWSE) { if (ui.stack.isNotEmpty()) vm.back() else vm.tab(Tab.BROWSE) }
    val w = world
    val top = ui.stack.lastOrNull()
    // Every screen keeps its scroll position while another one is open on top of it.
    val pages = rememberSaveableStateHolder()
    val open = ui.stack.mapIndexed { i, s -> "$i $s" }
    var kept by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        (kept - open.toSet()).forEach { pages.removeState(it) }
        kept = open
    }
    Scaffold(
        containerColor = Ink.bg,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (top !is Screen.Settings && top !is Screen.Hidden && w != null && w.pages.isNotEmpty()) Tabs(ui, vm::tab) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) { pages.SaveableStateProvider(open.lastOrNull() ?: ui.tab.name) {
            val page = when (top) { is Screen.Contents -> w?.page(top.page); is Screen.Part -> w?.page(top.page); else -> null }
            when {
                w == null -> Loading("Opening your lists", null)
                top is Screen.Settings -> SettingsScreen(vm, w)
                top is Screen.Hidden -> HiddenScreen(vm, ui, w, copied)
                w.pages.isEmpty() -> FirstRun(vm, ui)
                top is Screen.News -> NewsScreen(vm, w)
                page != null && top is Screen.Part -> PartScreen(vm, page, top.section, links)
                page != null -> if (page.reading) ReadingScreen(vm, page, links) else ContentsScreen(vm, page)
                ui.tab == Tab.SEARCH -> SearchTab(vm, ui, w, links)
                ui.tab == Tab.SAVED -> SavedTab(vm, w, links)
                else -> BrowseTab(vm, w)
            }
        } }
    }
}

@Composable
private fun Loading(text: String, progress: Float?) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    if (progress == null) CircularProgressIndicator() else CircularProgressIndicator(progress = { progress }, trackColor = Ink.line)
    Text(text, Modifier.padding(top = 16.dp), color = Ink.muted)
}

@Composable
private fun FirstRun(vm: MainViewModel, ui: Ui) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    if (ui.failed == null) Loading("Downloading FMHY. This only happens once.", progress)
    else Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(ui.failed, color = Ink.text, fontSize = 16.sp)
        Button(onClick = { vm.update(manual = false) }, modifier = Modifier.padding(top = 16.dp)) { Text("Try again") }
    }
}

@Composable
private fun Tabs(ui: Ui, go: (Tab) -> Unit) {
    NavigationBar(containerColor = Ink.card) {
        Tab.entries.forEach { t ->
            NavigationBarItem(
                selected = t == ui.tab, onClick = { go(t) }, label = { Text(t.label) },
                icon = { Icon(when (t) { Tab.BROWSE -> Icons.Filled.GridView; Tab.SEARCH -> Icons.Filled.Search; Tab.SAVED -> Icons.Filled.Bookmarks }, null) },
            )
        }
    }
}

@Composable
private fun BrowseTab(vm: MainViewModel, w: World) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("CMHY", Modifier.weight(1f), color = Ink.text, fontSize = 28.sp, fontWeight = FontWeight.Black)
            IconButton(onClick = { vm.open(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings", tint = Ink.text) }
        }
        progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), trackColor = Ink.line) }
        UpdateBanner(vm)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            val order = Pages.known.withIndex().associate { it.value.id to it.index }
            for (g in listOf(Group.START, Group.HIDDEN, Group.LISTS, Group.TOOLS, Group.MORE)) {
                val pages = w.pages.filter { it.group == g }.sortedBy { order[it.id] ?: 999 }
                if (pages.isEmpty() && g != Group.MORE) continue
                item(key = g.name) { Heading(g.title) }
                items(pages.chunked(2), key = { it.first().id }) { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { p -> PageCard(p.emoji, p.title, p.blurb, Modifier.weight(1f).fillMaxHeight()) { vm.open(p) } }
                        if (row.size == 1 && pages.size > 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (w.posts.isNotEmpty()) item(key = "news") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) { PageCard("📰", "News", "Monthly changes and announcements", Modifier.weight(1f)) { vm.open(Screen.News) } }
            }
        }
    }
}

@Composable
private fun PageCard(emoji: String, title: String, blurb: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, color = Ink.card, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(emoji, fontSize = 24.sp)
            Text(title, Modifier.padding(top = 8.dp), color = Ink.text, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
            if (blurb.isNotEmpty()) Text(blurb, Modifier.padding(top = 3.dp), color = Ink.muted, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun NewsScreen(vm: MainViewModel, w: World) {
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { TopBar("News", vm::back) }
        items(w.posts, key = { it.id }) { p ->
            Column(Modifier.fillMaxWidth().clickable { vm.open(p) }.padding(horizontal = 16.dp, vertical = 11.dp)) {
                Text(p.title, color = Ink.text, fontSize = 16.sp)
                if (p.date != null) Text(p.date, color = Ink.muted, fontSize = 13.sp)
            }
        }
    }
}

/** How many entries are under a heading, with the smaller headings below it. */
private fun total(p: Page, i: Int) = under(p, i).sumOf { p.sections[it].entries.size }

private fun under(p: Page, i: Int): List<Int> {
    if (p.sections[i].level > 1) return listOf(i)
    var end = i + 1
    while (end < p.sections.size && p.sections[end].level > 1) end++
    return (i until end).toList()
}

@Composable
private fun ContentsScreen(vm: MainViewModel, p: Page) {
    Column(Modifier.fillMaxSize()) {
        TopBar("${p.emoji} ${p.title}", vm::back) { IconButton(onClick = { vm.searchIn(p.id) }) { Icon(Icons.Filled.Search, "Search in ${p.title}", tint = Ink.text) } }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(p.sections) { i, s ->
                val n = total(p, i)
                if (n == 0 && s.items.isEmpty()) return@itemsIndexed
                val main = s.level == 1
                Row(
                    Modifier.fillMaxWidth().clickable { vm.open(Screen.Part(p.id, i)) }.padding(start = if (main) 16.dp else 32.dp, end = 16.dp, top = if (main) 16.dp else 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.title.ifEmpty { "About this page" }, Modifier.weight(1f), color = Ink.text, fontSize = if (main) 18.sp else 16.sp, fontWeight = if (main) FontWeight.Bold else FontWeight.Normal)
                    if (n > 0) Text("$n", color = Ink.muted, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun PartScreen(vm: MainViewModel, p: Page, section: Int, links: Links) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val keys = remember(saved) { saved.mapTo(HashSet()) { it.key } }
    var starred by rememberSaveable { mutableStateOf(false) }
    val parts = remember(p, section) { under(p, section) }
    val anyStar = remember(p, section) { parts.any { i -> p.sections[i].entries.any { it.mark.starred } } }
    Column(Modifier.fillMaxSize()) {
        TopBar(p.sections[section].title.ifEmpty { p.title }, vm::back) { if (anyStar) Choice("⭐ Only", starred) { starred = !starred } ; Spacer(Modifier.width(12.dp)) }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            parts.forEach { i ->
                val s = p.sections[i]
                val shown = if (starred) s.items.filter { it is Entry && it.mark.starred } else s.items
                if (i != section && shown.isNotEmpty()) item(key = "h$i") { Heading(s.title) }
                items(shown) { item -> ItemRow(vm, p, i, item, keys, links) }
            }
        }
    }
}

@Composable
private fun ReadingScreen(vm: MainViewModel, p: Page, links: Links) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val keys = remember(saved) { saved.mapTo(HashSet()) { it.key } }
    Column(Modifier.fillMaxSize()) {
        TopBar("${p.emoji} ${p.title}", vm::back)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (p.date != null) item { Text(p.date, Modifier.padding(horizontal = 16.dp), color = Ink.muted, fontSize = 14.sp) }
            p.sections.forEachIndexed { i, s ->
                if (s.title.isNotEmpty()) item(key = "h$i") {
                    if (s.level == 1) Heading(s.title) else Text(s.title, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), color = Ink.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                items(s.items) { item -> ItemRow(vm, p, i, item, keys, links) }
            }
        }
    }
}

@Composable
private fun ItemRow(vm: MainViewModel, p: Page, section: Int, item: Item, keys: Set<String>, links: Links) {
    when (item) {
        is Entry -> EntryRow(item.mark, item.title, item.url, item.note, item.links, links, item.key in keys, { vm.toggle(Hit(p, section, item)) })
        is Prose -> ProseRow(item, links)
    }
}

@Composable
private fun SearchTab(vm: MainViewModel, ui: Ui, w: World, links: Links) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val keys = remember(saved) { saved.mapTo(HashSet()) { it.key } }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (ui.query.isEmpty()) focus.requestFocus() }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = ui.query, onValueChange = vm::query, singleLine = true, shape = RoundedCornerShape(12.dp),
            placeholder = { Text("Search ${"%,d".format(w.entries)} entries") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (ui.query.isNotEmpty()) IconButton(onClick = { vm.query(""); focus.requestFocus() }) { Icon(Icons.Filled.Close, "Clear") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).focusRequester(focus),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("⭐ Only", ui.starred) { vm.starred(!ui.starred) }
            ui.scope?.let(w::page)?.let { p -> Choice("${p.title}  ✕", true) { vm.scope(null) } }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (ui.query.isBlank()) { item { Empty("Search by name or by what you need, like \"pdf editor\" or \"anime streaming\".") }; return@LazyColumn }
            if (ui.headings.isNotEmpty() && !ui.starred) items(ui.headings, key = { (p, i) -> "s ${p.id} $i" }) { (p, i) ->
                Row(Modifier.fillMaxWidth().clickable { vm.open(p, i) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.emoji, Modifier.padding(end = 12.dp), fontSize = 18.sp)
                    Column(Modifier.weight(1f)) {
                        Text(p.sections[i].title, color = Ink.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Section in ${p.title}", color = Ink.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Ink.muted)
                }
            }
            if (ui.hits.isEmpty() && ui.headings.isEmpty()) item { Empty(if (ui.starred || ui.scope != null) "Nothing found. Try turning off the filters above." else "Nothing found. Try fewer or different words.") }
            items(ui.hits) { h ->
                val e = h.entry
                EntryRow(e.mark, e.title, e.url, e.note, e.links, links, e.key in keys, { vm.toggle(h) }, listOf(h.page.title, h.page.sections[h.section].title).filter { it.isNotEmpty() }.joinToString(" › ")) { vm.open(h.page, h.section) }
            }
        }
    }
}

@Composable
private fun SavedTab(vm: MainViewModel, w: World, links: Links) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val shown = remember(saved, w) { saved.filter(vm::shown) }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Text("Saved", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp), color = Ink.text, fontSize = 28.sp, fontWeight = FontWeight.Black) }
        if (shown.isEmpty()) item { Empty("Tap the bookmark next to anything to keep it here.") }
        items(shown, key = { it.key }) { s ->
            val hit = remember(s, w) { w.find(s.page, s.key) }
            val e = hit?.entry
            val place = listOf(w.page(s.page)?.title.orEmpty(), s.section).filter { it.isNotEmpty() }.joinToString(" › ")
            EntryRow(
                e?.mark ?: markOf(s.mark), e?.title ?: s.title, e?.url ?: s.url, e?.note ?: s.note, e?.links.orEmpty(), links, true, { vm.unsave(s.key) },
                if (hit == null) "$place (no longer listed)" else place,
            ) { if (hit != null) vm.open(hit.page, hit.section) }
        }
    }
}
