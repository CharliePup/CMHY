package app.cmhy.ui

import android.text.format.Formatter
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.cmhy.BrowserActivity
import app.cmhy.core.host
import kotlinx.coroutines.delay

@Composable
fun BrowserScreen(b: BrowserActivity) {
    var shield by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    BackHandler { if (editing) editing = false else b.back() }
    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (editing) AddressBar(b.url, { editing = false }) { editing = false; b.go(it) }
            else Bar(b, { editing = true }) { shield = true }
            if (b.percent < 100) LinearProgressIndicator(progress = { if (b.ready) b.percent / 100f else 0f }, modifier = Modifier.fillMaxWidth().height(2.dp), trackColor = Ink.line)
            else Spacer(Modifier.height(2.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(factory = { b.web.apply { layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) } }, modifier = Modifier.fillMaxSize())
                if (!b.ready) Box(Modifier.fillMaxSize().background(Ink.bg), contentAlignment = Alignment.Center) { Text("Getting the ad filters ready…", color = Ink.muted) }
                val bad = b.unsafe
                if (bad != null) Column(Modifier.fillMaxSize().background(Ink.bg).padding(32.dp), verticalArrangement = Arrangement.Center) {
                    Text("This connection isn't safe", color = Ink.text, fontSize = 20.sp)
                    Text("$bad sent a certificate that doesn't check out, so the page wasn't loaded. The site may be broken, or someone may be intercepting it.", Modifier.padding(top = 8.dp), color = Ink.muted, fontSize = 15.sp)
                }
            }
            Notices(b)
        }
        val full = b.full
        // The page's own full-screen player, over everything else.
        if (full != null) AndroidView(
            factory = { FrameLayout(it) }, modifier = Modifier.fillMaxSize().background(Color.Black),
            update = { box ->
                if (full.parent !== box) {
                    (full.parent as? ViewGroup)?.removeView(full)
                    box.removeAllViews()
                    box.addView(full, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                }
            },
            onRelease = { it.removeAllViews() },
        )
    }
    if (shield) ShieldSheet(b) { shield = false }
    b.offer?.let { o ->
        AlertDialog(
            onDismissRequest = b::decline, containerColor = Ink.raised,
            title = { Text("Download this file?") },
            text = {
                val size = if (o.size > 0) Formatter.formatShortFileSize(LocalContext.current, o.size) + " from " else "From "
                Column { Text(o.name, color = Ink.text); Text(size + host(o.url), Modifier.padding(top = 6.dp), color = Ink.muted) }
            },
            confirmButton = { TextButton(onClick = { b.save(o) }) { Text("Download") } },
            dismissButton = { TextButton(onClick = b::decline) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Bar(b: BrowserActivity, edit: () -> Unit, shield: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val off = b.site in b.rules.adsOff
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = b::finish) { Icon(Icons.Filled.Close, "Close and return to the list", tint = Ink.text) }
        Row(
            Modifier.weight(1f).height(42.dp).background(Ink.card, RoundedCornerShape(10.dp)).clickable(onClickLabel = "Edit the address", onClick = edit).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val safe = b.url.startsWith("https", true)
            Icon(if (safe) Icons.Filled.Lock else Icons.Filled.LockOpen, if (safe) "Encrypted" else "Not encrypted", Modifier.size(15.dp), tint = if (safe) Ink.muted else Ink.rose)
            Text(host(b.url), color = Ink.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onClick = shield, contentPadding = PaddingValues(horizontal = 10.dp)) {
            Icon(Icons.Filled.Shield, if (off) "Ad blocking is off here" else "Ad blocking, ${b.blocked} blocked", tint = if (off) Ink.rose else Ink.accent)
            if (!off) Text("${b.blocked}", Modifier.padding(start = 5.dp), color = Ink.accent, fontSize = 14.sp)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Ink.text) }
            DropdownMenu(menu, { menu = false }, containerColor = Ink.raised) {
                Row(Modifier.padding(horizontal = 4.dp)) {
                    IconButton(onClick = { menu = false; b.web.goBack() }, enabled = b.ready && b.web.canGoBack()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Page back") }
                    IconButton(onClick = { menu = false; b.web.goForward() }, enabled = b.ready && b.web.canGoForward()) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Page forward") }
                    IconButton(onClick = { menu = false; b.web.reload() }) { Icon(Icons.Filled.Refresh, "Reload") }
                }
                DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; b.share() })
                DropdownMenuItem(text = { Text("Copy link") }, onClick = { menu = false; b.copy() })
                DropdownMenuItem(text = { Text(if (b.web.desktop) "Mobile site" else "Desktop site") }, onClick = { menu = false; b.web.desktop(!b.web.desktop) })
                DropdownMenuItem(text = { Text("Open in another browser") }, onClick = { menu = false; b.elsewhere() })
            }
        }
    }
}

@Composable
private fun AddressBar(url: String, cancel: () -> Unit, go: (String) -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(url, TextRange(0, url.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = cancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cancel", tint = Ink.text) }
        Box(Modifier.weight(1f).padding(end = 12.dp).height(42.dp).background(Ink.card, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                textStyle = TextStyle(color = Ink.text, fontSize = 15.sp), cursorBrush = SolidColor(Ink.accent),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go(text.text) }),
            )
        }
    }
}

/** What was stopped, with a way to let it through. */
@Composable
private fun Notices(b: BrowserActivity) {
    val s = b.stop
    val app = b.app
    // Ads are only mentioned. Nobody needs to answer those.
    LaunchedEffect(s) { if (s?.isAd == true) { delay(4_000); if (b.stop == s) b.stop = null } }
    if (s != null) Notice(if (s.isAd) "Stopped an ad from ${s.toSite}" else "Stopped a jump to ${s.toSite}", { b.stop = null }) {
        TextButton(onClick = { b.allow(false) }) { Text("Open once") }
        TextButton(onClick = { b.allow(true) }) { Text("Always allow") }
    } else if (app != null) Notice(if (app.startsWith("magnet:")) "Open this magnet link in your torrent app?" else "This page wants to open another app (${app.substringBefore(':')})", { b.app = null }) {
        TextButton(onClick = b::openApp) { Text("Open") }
    }
}

@Composable
private fun Notice(text: String, close: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ink.raised).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = Ink.text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = close) { Icon(Icons.Filled.Close, "Dismiss", tint = Ink.muted) }
        }
        Row(content = actions)
    }
}

@Composable
private fun ShieldSheet(b: BrowserActivity, close: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, containerColor = Ink.card) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(b.site, Modifier.padding(horizontal = 16.dp), color = Ink.text, fontSize = 20.sp)
            Toggle("Block ads here", "Turn off if the site won't work with it", b.site !in b.rules.adsOff) { b.ads(it) }
            Toggle("Stop redirects and pop-ups here", "You're asked before the page takes you to another site", b.site !in b.rules.jumpsOn) { b.jumps(it) }
            if (b.blocked > 0) {
                Text("Blocked on this page", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), color = Ink.muted, fontSize = 14.sp)
                b.web.blockedSites.entries.sortedByDescending { it.value }.take(30).forEach { (site, n) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(site, Modifier.weight(1f), color = Ink.text, fontSize = 14.sp)
                        Text("$n", color = Ink.muted, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}
