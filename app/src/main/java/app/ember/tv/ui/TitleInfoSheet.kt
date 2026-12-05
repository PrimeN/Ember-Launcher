package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.SportsMma
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.MoodBad
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.ember.tv.DetailsUi
import app.ember.tv.data.Meta
import app.ember.tv.data.Person
import app.ember.tv.data.RatingSource

/** A button on the sheet: the main one is filled when focused. */
internal data class SheetAction(val label: String, val icon: ImageVector? = null, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * #616: "About and more" as a details sheet: kind and director over the title (or its logo), the
 * info line, the story, the main rating, the actions, then the top cast and titles like it.
 */
@Composable
internal fun TitleInfoSheet(
    d: DetailsUi,
    ratingSources: List<RatingSource>,
    play: SheetAction?,
    extras: List<SheetAction>,
    moreLikeThis: List<Meta>,
    onPerson: (Person) -> Unit,
    onOpen: (Meta) -> Unit,
    close: () -> Unit,
) {
    val meta = d.meta
    val accent = Accents.getOrElse(LocalAccentIndex.current) { Accents[0] }.second
    val first = remember { FocusRequester() }
    TvDialog(close, width = 1120.dp, height = 640.dp, contentPadding = 36.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Kind, then the director, who opens their page.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(kindLabel(meta.type), color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    d.credits?.people.orEmpty().firstOrNull { it.isCrew && it.role?.contains("director", true) == true }?.let { director ->
                        SheetPill(director.name.uppercase() + "  ›", accent) { onPerson(director) }
                    }
                }
                if (meta.logo != null) {
                    ArtworkImage(meta.logo, meta.name, Modifier.heightIn(max = 96.dp).widthIn(max = 440.dp), contentScale = ContentScale.Fit)
                } else {
                    Text(meta.name, fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(TitleInfoLine.text(meta.type, d.episode?.released ?: meta.releaseInfo, meta.genres, meta.runtime, d.facts, maxGenres = 3),
                    fontSize = 16.sp, color = Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                d.episode?.let { ep ->
                    Text("S${ep.season} · E${ep.episode}" + ep.title.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                (d.episode?.overview?.takeIf { it.isNotBlank() } ?: meta.description)?.let {
                    Text(it, fontSize = 15.sp, lineHeight = 22.sp, color = Fg.copy(alpha = .85f), maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            // #617: the parents guide as icons, where the rating was.
            d.parentsGuide?.takeIf { it.isNotEmpty() }?.let { AdvisoryBox(it) }
        }
        // Actions.
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            play?.let { SheetButton(it.label, it.icon ?: Icons.Outlined.PlayArrow, primary = true, enabled = it.enabled, modifier = Modifier.focusRequester(first)) { it.onClick() } }
            extras.forEachIndexed { i, it -> SheetButton(it.label, it.icon, enabled = it.enabled, onClick = it.onClick,
                modifier = if (play == null && i == 0) Modifier.focusRequester(first) else Modifier) }
            SheetButton("Close", null, onClick = close, modifier = if (play == null && extras.isEmpty()) Modifier.focusRequester(first) else Modifier)
        }
        Box(Modifier.padding(vertical = 18.dp).fillMaxWidth().height(1.dp).background(Fg.copy(alpha = .12f)))
        // Top cast | more like this.
        // #617: four, so each photo has its full size.
        val cast = d.credits?.people.orEmpty().filterNot { it.isCrew }.take(4)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            if (cast.isNotEmpty()) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetHeading("Top cast")
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { cast.forEach { p -> CastFace(p) { onPerson(p) } } }
            }
            if (moreLikeThis.isNotEmpty()) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetHeading("More like this")
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { moreLikeThis.take(5).forEach { m -> SheetPoster(m) { onOpen(m) } } }
            }
        }
        if (d.metaSources.isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            Text("Details from " + d.metaSources.joinToString(" and "), color = Mute, fontSize = 12.sp)
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

private fun kindLabel(type: String) = when (type) { "movie" -> "FILM"; "anime" -> "ANIME"; else -> "SERIES" }

@Composable
private fun SheetHeading(text: String) = Text(text.uppercase(), fontSize = 13.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)

/**
 * #617: the parents guide as small icons, one per category, coloured by severity (red severe,
 * amber moderate, green mild); the category and severity are read out by screen readers.
 */
@Composable
private fun AdvisoryBox(guide: List<app.ember.tv.tracker.ParentsGuide.Entry>) {
    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Fg.copy(alpha = .06f)).border(1.dp, Fg.copy(alpha = .12f), RoundedCornerShape(18.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("PARENTS GUIDE", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            guide.forEach { e ->
                val (bg, fg) = when (e.severity) {
                    "Severe" -> Color(0x33FF6B5E) to Color(0xFFFFB4AB)
                    "Moderate" -> Color(0x33F2C14E) to Color(0xFFF7D98A)
                    else -> Color(0x337BD88F) to Color(0xFFB4EBC0)
                }
                Box(Modifier.size(36.dp).clip(CircleShape).background(bg)
                    .semantics { contentDescription = "${e.category}: ${e.severity}" }, contentAlignment = Alignment.Center) {
                    Icon(advisoryIcon(e.category), null, Modifier.size(20.dp), tint = fg)
                }
            }
        }
    }
}

private fun advisoryIcon(category: String): ImageVector = when (category) {
    "Sex & nudity" -> Icons.Outlined.FavoriteBorder
    "Violence" -> Icons.Outlined.SportsMma
    "Profanity" -> Icons.Outlined.ChatBubbleOutline
    "Alcohol & drugs" -> Icons.Outlined.LocalBar
    else -> Icons.Outlined.MoodBad
}

@Composable
private fun SheetPill(text: String, accent: Color, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Focusable(onClick, Modifier.onFocusChanged { focused = it.isFocused }, radius = TvTokens.Shape.Pill, container = Color.Transparent,
        focusedContainer = accent.copy(alpha = .22f), outline = false, focusedScale = TvTokens.Focus.Control) {
        Text(text, Modifier.border(1.dp, accent.copy(alpha = if (focused) 1f else .5f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 5.dp),
            color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1)
    }
}

@Composable
private fun SheetButton(label: String, icon: ImageVector?, primary: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Focusable(onClick, modifier.onFocusChanged { focused = it.isFocused }.testTag("sheet_${label.lowercase().replace(' ', '_')}"),
        radius = TvTokens.Shape.Pill, enabled = enabled,
        container = if (primary) Fg.copy(alpha = .14f) else Fg.copy(alpha = .07f), focusedContainer = Fg, focusedContent = Ink,
        outline = false, focusedScale = TvTokens.Focus.Control) {
        Row(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, null, Modifier.size(20.dp)) }
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** A round photo with the name and character under it. */
@Composable
private fun CastFace(p: Person, onClick: () -> Unit) {
    Column(Modifier.width(100.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Focusable(onClick, radius = TvTokens.Shape.Pill, container = PanelHi, focusedScale = TvTokens.Focus.Control) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(PanelHi), contentAlignment = Alignment.Center) {
                if (p.photo != null) ArtworkImage(p.photo, p.name, Modifier.fillMaxSize())
                else Text(p.name.split(' ').mapNotNull { it.firstOrNull()?.uppercaseChar() }.take(2).joinToString(""), fontSize = 22.sp, color = Mute)
            }
        }
        Text(p.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        p.role?.let { Text(it, fontSize = 12.sp, color = Mute, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun SheetPoster(m: Meta, onClick: () -> Unit) {
    Focusable(onClick, card = true) {
        Box(Modifier.width(92.dp).height(138.dp).background(PanelHi), contentAlignment = Alignment.Center) {
            if (m.poster != null) ArtworkImage(m.poster, m.name, Modifier.fillMaxSize())
            else Text(m.name, fontSize = 12.sp, color = Mute, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
        }
    }
}
