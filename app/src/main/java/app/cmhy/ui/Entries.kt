package app.cmhy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cmhy.core.Kind
import app.cmhy.core.Link
import app.cmhy.core.Mark
import app.cmhy.core.Prose
import app.cmhy.core.Span
import app.cmhy.core.host

/** What the screens can do with links. */
class Links(val open: (String) -> Unit, val copy: (String) -> Unit)

/** A tap opens the main link and holding copies it. The other links are chips, big enough to hit on a phone. */
@Composable
fun EntryRow(
    mark: Mark, title: String, url: String?, note: String, more: List<Link>, links: Links,
    saved: Boolean, onSave: () -> Unit, place: String? = null, onPlace: () -> Unit = {},
) {
    var all by remember(title, url) { mutableStateOf(false) }
    val tap = if (url == null) Modifier else Modifier.combinedClickable(onLongClickLabel = "Copy link", onLongClick = { links.copy(url) }) { links.open(url) }
    Row(Modifier.fillMaxWidth().then(tap).padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (place != null) Text(place, Modifier.combinedClickable(onClick = onPlace), color = Ink.accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (mark != Mark.NONE) Text(mark.symbol, Modifier.semantics { contentDescription = mark.meaning }, fontSize = 15.sp)
                Text(title, color = if (mark.starred) Ink.gold else Ink.text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
            }
            if (note.isNotEmpty()) Text(note, color = Ink.muted, fontSize = 14.sp, lineHeight = 19.sp)
            val site = host(url)
            if (site.isNotEmpty() && !site.equals(title, true)) Text(site, color = Ink.muted.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (more.isNotEmpty()) FlowRow(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val few = if (all || more.size <= 6) more else more.take(5)
                few.forEach { l -> Chip(l.label, { links.open(l.url) }, { links.copy(l.url) }) }
                if (few.size < more.size) Chip("${more.size - few.size} more", { all = true }, null)
            }
        }
        IconButton(onClick = onSave) {
            Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, if (saved) "Remove $title from saved" else "Save $title", tint = if (saved) Ink.accent else Ink.muted)
        }
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit, onHold: (() -> Unit)?) {
    Surface(color = Ink.raised, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, Ink.line)) {
        Text(label, Modifier.combinedClickable(onLongClick = onHold, onClick = onClick).padding(horizontal = 11.dp, vertical = 8.dp), color = Ink.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ProseRow(p: Prose, links: Links) {
    val text = rich(p.spans, links)
    when (p.kind) {
        Kind.NOTE, Kind.WARNING -> Text(
            text,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(if (p.kind == Kind.WARNING) androidx.compose.ui.graphics.Color(0xFF3D2422) else Ink.card, RoundedCornerShape(10.dp)).padding(12.dp),
            color = if (p.kind == Kind.WARNING) Ink.rose else Ink.muted, fontSize = 14.sp, lineHeight = 20.sp,
        )
        Kind.QUESTION -> Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp), color = Ink.text, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
        Kind.BULLET -> Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
            Text("•", Modifier.width(16.dp), color = Ink.accent, fontSize = 15.sp, lineHeight = 22.sp)
            Text(text, color = Ink.text, fontSize = 15.sp, lineHeight = 22.sp)
        }
        Kind.TEXT -> Text(text, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = Ink.text, fontSize = 15.sp, lineHeight = 22.sp)
    }
}

@Composable
private fun rich(spans: List<Span>, links: Links) = remember(spans, links) {
    buildAnnotatedString {
        spans.forEach { s ->
            val weight = if (s.bold) FontWeight.SemiBold else null
            val url = s.url
            if (url == null) withStyle(SpanStyle(fontWeight = weight)) { append(s.text) }
            else withLink(LinkAnnotation.Clickable(url, TextLinkStyles(SpanStyle(color = Ink.accent, fontWeight = weight))) { links.open(url) }) { append(s.text) }
        }
    }
}
