package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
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
    extras: List<SheetAction>,
    moreLikeThis: List<Meta>,
    onPerson: (Person) -> Unit,
    onOpen: (Meta) -> Unit,
    close: () -> Unit,
    /** #636: the show's logo or name opens About the series. */
    onTitle: (() -> Unit)? = null,
    /** #637: the shown episode's directors and writers, when known. */
    episodeCrew: List<Person> = emptyList(),
) {
    val meta = d.meta
    val accent = Accents.getOrElse(LocalAccentIndex.current) { Accents[0] }.second
    val first = remember { FocusRequester() }
    // #618: sized to fit a 960×540 TV screen. #634: no scrolling; the logo gives up height so all of it fits.
    TvDialog(close, width = 1120.dp, height = 640.dp, contentPadding = 28.dp) {
        Row(Modifier.fillMaxWidth().weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Kind, then the director, who opens their page.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(kindLabel(meta.type), color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    d.credits?.people.orEmpty().firstOrNull { it.isCrew && it.role?.contains("director", true) == true }?.let { director ->
                        SheetPill(director.name.uppercase() + "  ›", accent) { onPerson(director) }
                    }
                }
                // #631: the logo needs a real size to load (with only a maximum it measured as nothing);
                // the name shows when there is no logo or it cannot be loaded.
                var logoFailed by remember(meta.logo) { mutableStateOf(false) }
                // #634: measured last, so it shrinks to the room left rather than pushing the sheet off screen.
                Box(Modifier.weight(1f, fill = false)) {
                    TitleMark(onTitle, if (onTitle != null && extras.isEmpty()) Modifier.focusRequester(first) else Modifier) {
                        if (meta.logo != null && !logoFailed) {
                            ArtworkImage(meta.logo, meta.name, Modifier.height(64.dp).width(380.dp), contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart, onError = { logoFailed = true })
                        } else {
                            Text(meta.name, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(TitleInfoLine.text(meta.type, d.episode?.released ?: meta.releaseInfo, meta.genres, meta.runtime, d.facts, maxGenres = 3),
                    fontSize = 16.sp, color = Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                d.episode?.let { ep ->
                    Text("S${ep.season} · E${ep.episode}" + ep.title.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                (d.episode?.overview?.takeIf { it.isNotBlank() } ?: meta.description)?.let {
                    Text(it, fontSize = 14.sp, lineHeight = 20.sp, color = Fg.copy(alpha = .85f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                // #632: who directed and wrote it, under the story. #635: each name opens their page, set apart
                // from the story. #637: an episode's own directors and writers, else the show's creators.
                val crew = (if (d.episode != null && episodeCrew.isNotEmpty()) episodeCrew else d.credits?.people.orEmpty()).filter { it.isCrew }
                fun people(match: (String) -> Boolean) = crew.filter { p -> p.role?.lowercase()?.let(match) == true }.distinctBy { it.name }
                val directors = people { it.contains("director") && !it.contains("photography") && !it.contains("art ") && !it.contains("casting") }
                val writers = people { it.contains("writ") || it.contains("screenplay") || it.contains("story") || it.contains("novel") }
                val creators = people { it.contains("creator") }
                if (directors.isNotEmpty() || writers.isNotEmpty() || creators.isNotEmpty()) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CrewLine(if (directors.size > 1) "Directors" else "Director", directors, accent, onPerson)
                        CrewLine(if (writers.size > 1) "Writers" else "Writer", writers, accent, onPerson)
                        CrewLine("Created by", creators, accent, onPerson)
                    }
                }
            }
            // #623: the age rating, then the parents guide, in matching cards.
            val rating = meta.ageRating?.trim()?.takeIf { it.isNotEmpty() }
            val guide = d.parentsGuide.orEmpty()
            if (rating != null || guide.isNotEmpty()) Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rating?.let { AgeRatingBox(it, Modifier.fillMaxWidth()) }
                if (guide.isNotEmpty()) AdvisoryBox(guide, Modifier.fillMaxWidth())
            }
        }
        // Actions; #622: no Play or Resume here, the details page has it.
        if (extras.isNotEmpty()) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            extras.forEachIndexed { i, it -> SheetButton(it.label, it.icon, enabled = it.enabled, onClick = it.onClick,
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) }
        }
        Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().height(1.dp).background(Fg.copy(alpha = .12f)))
        // Top cast | more like this.
        // #630: four posters at the right end; the cast takes all the room left. #638: and scrolls through everyone.
        val allCast = d.credits?.people.orEmpty().filterNot { it.isCrew }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            if (allCast.isNotEmpty()) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetHeading("Top cast")
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(allCast.size, key = { "${allCast[it].name}|$it" }) { i -> CastFace(allCast[i]) { onPerson(allCast[i]) } }
                }
            } else Spacer(Modifier.weight(1f))
            if (moreLikeThis.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetHeading("More like this")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { moreLikeThis.take(4).forEach { m -> SheetPoster(m) { onOpen(m) } } }
            }
        }
        // #633: shows leave out where the details came from.
        if (meta.type == "movie" && d.metaSources.isNotEmpty()) Text("Details from " + d.metaSources.joinToString(" and "), color = Mute, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

private fun kindLabel(type: String) = when (type) { "movie" -> "FILM"; "anime" -> "ANIME"; else -> "SERIES" }

@Composable
private fun SheetHeading(text: String) = Text(text.uppercase(), fontSize = 13.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)

/**
 * #619: the parents guide as short words, each with a coloured dot for how strong it is:
 * red severe, amber moderate, green mild.
 */
@Composable
private fun AdvisoryBox(guide: List<app.ember.tv.tracker.ParentsGuide.Entry>, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Fg.copy(alpha = .06f)).border(1.dp, Fg.copy(alpha = .12f), RoundedCornerShape(16.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("PARENTS GUIDE", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        guide.sortedBy { it.rank }.forEach { e ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "${e.category}: ${e.severity}" }) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(severityColour(e.severity)))
                Text(shortCategory(e.category), fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** #623: the age rating in a card that matches the parents guide. */
@Composable
private fun AgeRatingBox(rating: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Fg.copy(alpha = .06f)).border(1.dp, Fg.copy(alpha = .12f), RoundedCornerShape(16.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) { contentDescription = "Age rating $rating" },
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("AGE RATING", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        Text(rating, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private fun severityColour(severity: String) = when (severity) {
    "Severe" -> Color(0xFFFF5A4E)
    "Moderate" -> Color(0xFFF2C14E)
    else -> Color(0xFF5BD07A)
}

private fun shortCategory(category: String) = when (category) {
    "Sex & nudity" -> "Sex & nudity"
    "Alcohol & drugs" -> "Alcohol & drugs"
    "Frightening scenes" -> "Scary scenes"
    else -> category
}

@Composable
private fun CrewLine(label: String, people: List<Person>, accent: Color, onPerson: (Person) -> Unit) {
    if (people.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Mute, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(80.dp))
        people.take(4).forEach { p -> SheetPill(p.name, accent) { onPerson(p) } }
    }
}

/** #636: the logo or name, which opens About the series when [onClick] is set. */
@Composable
private fun TitleMark(onClick: (() -> Unit)?, modifier: Modifier, content: @Composable () -> Unit) {
    if (onClick == null) { content(); return }
    Focusable(onClick, modifier, radius = TvTokens.Shape.Card, container = Color.Transparent, focusedScale = TvTokens.Focus.Control) {
        Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { content() }
    }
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
    Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Focusable(onClick, radius = TvTokens.Shape.Pill, container = PanelHi, focusedScale = TvTokens.Focus.Control) {
            Box(Modifier.size(60.dp).clip(CircleShape).background(PanelHi), contentAlignment = Alignment.Center) {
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
        // #618: a whole poster, 2:3.
        Box(Modifier.width(64.dp).height(96.dp).background(PanelHi), contentAlignment = Alignment.Center) {
            if (m.poster != null) ArtworkImage(m.poster, m.name, Modifier.fillMaxSize())
            else Text(m.name, fontSize = 12.sp, color = Mute, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
        }
    }
}
