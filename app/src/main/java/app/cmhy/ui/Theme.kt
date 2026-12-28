package app.cmhy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Ink {
    val bg = Color(0xFF10181C)
    val card = Color(0xFF19242A)
    val raised = Color(0xFF223038)
    val line = Color(0xFF32444E)
    val text = Color(0xFFEFF5F4)
    val muted = Color(0xFFA3B5BA)
    val accent = Color(0xFF8FE3B0)
    val onAccent = Color(0xFF06281A)
    val mint = Color(0xFF8FE3B0)
    val gold = Color(0xFFFFCF5C)
    val rose = Color(0xFFFF9A8F)
}

private val colors = darkColorScheme(
    primary = Ink.accent, onPrimary = Ink.onAccent, primaryContainer = Color(0xFF1F4A36), onPrimaryContainer = Color(0xFFC4F5D8),
    secondary = Ink.accent, onSecondary = Ink.onAccent, secondaryContainer = Color(0xFF1F4A36), onSecondaryContainer = Color(0xFFC4F5D8),
    background = Ink.bg, onBackground = Ink.text, surface = Ink.bg, onSurface = Ink.text, surfaceVariant = Ink.raised, onSurfaceVariant = Ink.muted,
    surfaceContainerLowest = Ink.bg, surfaceContainerLow = Ink.card, surfaceContainer = Ink.card, surfaceContainerHigh = Ink.raised, surfaceContainerHighest = Ink.raised,
    outline = Color(0xFF5C727C), outlineVariant = Ink.line, error = Ink.rose,
)

@Composable
fun CmhyTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, note: String? = null) {
    Column(modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)) {
        Text(text, color = Ink.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (note != null) Text(note, color = Ink.muted, fontSize = 14.sp)
    }
}

@Composable
fun Choice(label: String, on: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(8.dp), color = if (on) Ink.accent else Ink.card, border = BorderStroke(1.dp, if (on) Ink.accent else Ink.line)) {
        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = if (on) Ink.onAccent else Ink.text, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun TopBar(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Ink.text) }
        Text(title, Modifier.weight(1f), color = Ink.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun Toggle(title: String, note: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!on) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Ink.text, fontSize = 16.sp)
            Text(note, color = Ink.muted, fontSize = 14.sp)
        }
        Switch(checked = on, onCheckedChange = change)
    }
}

@Composable
fun Empty(text: String) = Text(text, Modifier.padding(horizontal = 16.dp, vertical = 24.dp), color = Ink.muted, fontSize = 16.sp)
