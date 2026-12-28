package app.cmhy.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cmhy.BuildConfig
import app.cmhy.MainViewModel
import app.cmhy.UpdateState
import app.cmhy.UpdateWorker
import app.cmhy.Updater

/** Shown above the lists only while there is something to install. */
@Composable
fun UpdateBanner(vm: MainViewModel) {
    val state by Updater.state.collectAsStateWithLifecycle()
    val s = state
    val release = when (s) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Installing -> s.release
        else -> return
    }
    Surface(Modifier.fillMaxWidth(), color = Ink.card) { Column {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CMHY build ${release.build}", color = Ink.text, fontSize = 15.sp)
                Text(
                    release.notes.lineSequence().firstOrNull().orEmpty().ifBlank { "A new version is ready" },
                    color = Ink.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            when (s) {
                is UpdateState.Available -> TextButton(onClick = { vm.installUpdate(release) }) { Text("Update") }
                is UpdateState.Downloading -> Text("${(s.progress * 100).toInt()}%", Modifier.padding(12.dp), color = Ink.mint)
                else -> Text("Installing…", Modifier.padding(12.dp), color = Ink.mint)
            }
        }
        if (s is UpdateState.Downloading) {
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), trackColor = Ink.line)
        }
    } }
}

@Composable
fun UpdateSettings(vm: MainViewModel) {
    val context: Context = LocalContext.current
    val state by Updater.state.collectAsStateWithLifecycle()
    val s = state
    var auto by remember { mutableStateOf(vm.prefs.autoUpdate) }
    var hasKey by remember { mutableStateOf(vm.prefs.updateKey != null) }
    var editing by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth()) {
        Toggle("Update automatically", "Installs new builds over Wi-Fi while you aren't using CMHY", auto) {
            auto = it
            vm.prefs.autoUpdate = it
            UpdateWorker.schedule(context, it)
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Build ${BuildConfig.VERSION_CODE}. " + when (s) {
                    is UpdateState.Checking -> "Checking…"
                    is UpdateState.UpToDate -> "This is the newest one."
                    is UpdateState.Available -> "Build ${s.release.build} is available."
                    is UpdateState.Downloading -> "Downloading build ${s.release.build}, ${(s.progress * 100).toInt()}%"
                    is UpdateState.Installing -> "Installing build ${s.release.build}…"
                    is UpdateState.NeedsKey -> if (hasKey) "GitHub refused the update key. It may have expired." else "An update key is needed."
                    is UpdateState.Failed -> s.message
                    is UpdateState.Idle -> ""
                },
                color = if (s is UpdateState.Failed || s is UpdateState.NeedsKey) Ink.rose else Ink.muted, fontSize = 14.sp,
            )
            if (editing || (s is UpdateState.NeedsKey)) {
                Text(
                    "Your GitHub repository is private, so CMHY needs a read-only key for it. On the GitHub page, choose " +
                        "“Only select repositories”, pick ${BuildConfig.UPDATE_REPO.substringAfter('/')}, then generate the key and copy it.",
                    color = Ink.muted, fontSize = 13.sp,
                )
                OutlinedButton(onClick = {
                    val url = "https://github.com/settings/personal-access-tokens/new?name=CMHY+updates&description=Read-only+key+for+app+updates" +
                        "&target_name=${BuildConfig.UPDATE_REPO.substringBefore('/')}&expires_in=365&contents=read"
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }, modifier = Modifier.fillMaxWidth()) { Text("Create a key on GitHub") }
                OutlinedTextField(
                    value = key, onValueChange = { key = it }, label = { Text("Paste the key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    vm.prefs.updateKey = key.trim()
                    key = ""
                    hasKey = true
                    editing = false
                    vm.checkForUpdate(manual = true)
                }, enabled = key.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Save key") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s is UpdateState.Available) {
                        Button(onClick = { vm.installUpdate(s.release) }) { Text("Update now") }
                    } else {
                        OutlinedButton(
                            onClick = { vm.checkForUpdate(manual = true) },
                            enabled = s !is UpdateState.Checking && s !is UpdateState.Downloading,
                        ) { Text("Check now") }
                    }
                    TextButton(onClick = { editing = true }) { Text(if (hasKey) "Change key" else "Add key") }
                }
            }
        }
    }
}
