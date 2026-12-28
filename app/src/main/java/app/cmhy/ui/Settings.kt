package app.cmhy.ui

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cmhy.MainViewModel
import app.cmhy.R
import app.cmhy.Screen
import app.cmhy.Ui
import app.cmhy.core.Pages
import app.cmhy.core.SiteRules
import app.cmhy.core.World

@Composable
fun SettingsScreen(vm: MainViewModel, w: World) {
    val progress by vm.progress.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        TopBar("Settings", vm::back) { Logo { vm.open(Screen.Hidden) } }
        Heading("Lists", note = if (vm.prefs.checked == 0L) "Not downloaded yet" else "%,d entries, last checked %s".format(w.entries, ago(vm.prefs.checked)))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.update(manual = true) }, enabled = progress == null, modifier = Modifier.fillMaxWidth()) { Text(if (progress == null) "Update now" else "Updating…") }
            Text("Everything here is written by the FMHY community and comes from its GitHub page. It's kept on your phone, so it also works offline.", color = Ink.muted, fontSize = 13.sp)
        }
        Heading("Browser")
        BrowserSettings(vm)
        Heading("App updates")
        UpdateSettings(vm)
    }
}

@Composable
private fun BrowserSettings(vm: MainViewModel) {
    var own by remember { mutableStateOf(vm.prefs.ownBrowser) }
    var rules by remember { mutableStateOf(vm.prefs.rules) }
    Toggle("Open links in CMHY", "Uses the built-in browser, which blocks ads, pop-ups and redirects", own) { own = it; vm.prefs.ownBrowser = it }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val exceptions = rules.adsOff.size + rules.jumpsOn.size + rules.allowed.size
        if (exceptions > 0) OutlinedButton(onClick = { rules = SiteRules(); vm.prefs.rules = rules; vm.say("Blocking is back on everywhere") }, modifier = Modifier.fillMaxWidth()) {
            Text(if (exceptions == 1) "Remove 1 exception you made" else "Remove $exceptions exceptions you made")
        }
        OutlinedButton(onClick = vm::clearBrowser, modifier = Modifier.fillMaxWidth()) { Text("Clear cookies and site data") }
    }
}

private fun ago(time: Long) = DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)

/** The app's logo. Five taps in a row, each within two seconds of the last, call [open]. */
@Composable
private fun Logo(open: () -> Unit) {
    var taps by remember { mutableStateOf(0) }
    var last by remember { mutableStateOf(0L) }
    val quiet = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(end = 12.dp).size(44.dp).clip(CircleShape).background(Ink.accent)
            // No ripple, so nothing hints that the logo does anything.
            .clickable(interactionSource = quiet, indication = null) {
                val now = SystemClock.elapsedRealtime()
                taps = if (now - last < 2_000) taps + 1 else 1
                last = now
                if (taps >= 5) { taps = 0; open() }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_fg), "CMHY", Modifier.requiredSize(66.dp))
    }
}

@Composable
fun HiddenScreen(vm: MainViewModel, ui: Ui, w: World, copied: () -> String) {
    val page = w.page(Pages.HIDDEN)
    // Read again whenever the lists change, which is when any of this can.
    val have = remember(w, ui.fetching) { vm.hasHidden }
    val on = remember(w, ui.fetching) { vm.prefs.hiddenOn }
    var editing by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(vm.prefs.pasteLink) }
    var password by remember { mutableStateOf(vm.prefs.pastePassword) }
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        TopBar("Content", vm::back)
        if (have) {
            Toggle("Show adult list", "Adds it to Browse, search and your saved entries", on, vm::showHidden)
            Text(
                (if (page != null) "%,d entries, last ".format(page.count) else "Last ") + "updated " + remember(w) { ago(vm.prefs.pasteChecked) },
                Modifier.padding(horizontal = 16.dp), color = Ink.muted, fontSize = 13.sp,
            )
        }
        if (!have || editing) {
            Heading(if (have) "Change the link" else "Add your list", note = "The link and password stay on this phone.")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(link, { link = it }, label = { Text("Paste link") }, singleLine = true, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                Button(onClick = { vm.fetchHidden(link, password) }, enabled = link.isNotBlank() && !ui.fetching, modifier = Modifier.fillMaxWidth()) { Text(if (ui.fetching) "Unlocking…" else "Unlock and show") }
                Text("If that doesn't work, open the paste in your browser, copy all of its text, then come back.", color = Ink.muted, fontSize = 13.sp)
                OutlinedButton(onClick = { vm.pasteHidden(copied()) }, enabled = !ui.fetching, modifier = Modifier.fillMaxWidth()) { Text("Use the text I copied") }
            }
        }
        if (ui.hiddenError != null) Text(ui.hiddenError, Modifier.padding(16.dp), color = Ink.rose, fontSize = 14.sp)
        if (have) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (vm.prefs.pasteLink.isNotEmpty() && !editing) OutlinedButton(onClick = { vm.fetchHidden(vm.prefs.pasteLink, vm.prefs.pastePassword) }, enabled = !ui.fetching, modifier = Modifier.fillMaxWidth()) { Text(if (ui.fetching) "Updating…" else "Update now") }
            if (!editing) OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) { Text("Change the link") }
            TextButton(onClick = { if (sure) { sure = false; editing = false; link = ""; password = ""; vm.forgetHidden() } else sure = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (sure) "Tap again to delete the list and its saved entries" else "Remove from this phone", color = Ink.rose)
            }
        }
    }
}
