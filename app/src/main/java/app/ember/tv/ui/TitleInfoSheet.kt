package app.ember.tv.ui

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import app.ember.tv.data.mediaKey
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
    // #623: the age rating and the parents guide. #676: the rating from TMDB when the addon gives none.
    val fetched by androidx.compose.runtime.produceState<String?>(null, meta.tmdbId, meta.imdb) {
        if (meta.ageRating.isNullOrBlank()) value = app.ember.tv.tracker.Tmdb.ageRating(meta.type == "movie", meta.tmdbId, meta.imdb)
    }
    val rating = meta.ageRating?.trim()?.takeIf { it.isNotEmpty() } ?: fetched
    val guide = d.parentsGuide.orEmpty()
    // #926: one rating: the first chosen rating source that has a score for this title.
    val shownRatings = ratingSources.filter { d.ratings[it.id] != null }.take(1)
    // #632/#637: who directed and wrote it: an episode's own crew, else the show's creators.
    val crew = (if (d.episode != null && episodeCrew.isNotEmpty()) episodeCrew else d.credits?.people.orEmpty()).filter { it.isCrew }
    fun people(match: (String) -> Boolean) = crew.filter { p -> p.role?.lowercase()?.let(match) == true }.distinctBy { it.name }
    val directors = people { it.contains("director") && !it.contains("photography") && !it.contains("art ") && !it.contains("casting") }
    val writers = people { it.contains("writ") || it.contains("screenplay") || it.contains("story") || it.contains("novel") }
    val creators = people { it.contains("creator") }
    val allCast = d.credits?.people.orEmpty().filterNot { it.isCrew }
    // #922: a full page like the person page: the title's backdrop fading in at the top right, its poster
    // and facts down the left, and the story, crew, actions, cast and titles like it on the right.
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogMotion()
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides Fg) {
            // #670: focus lands inside, on the first thing that takes it.
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos { }
                if (runCatching { first.requestFocus() }.isFailure) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Next)
            }
            Box(Modifier.fillMaxSize().background(Ink)) {
                (meta.background ?: d.episode?.thumbnail)?.let { backdrop ->
                    Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.66f).height(330.dp)) {
                        ArtworkImage(backdrop, null, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Ink, Ink.copy(alpha = 0.55f), Color.Transparent))))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.6f), Ink))))
                    }
                }
                Row(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    // #923: the poster, then the facts in cards exactly as wide as it; the poster gives up
                    // height (and so width) until everything fits on the screen.
                    PosterAndFacts(Modifier.fillMaxHeight(), poster = {
                        Box(Modifier.clip(RoundedCornerShape(TvTokens.Shape.Card.dp)).background(PanelHi), contentAlignment = Alignment.Center) {
                            if (meta.poster != null) ArtworkImage(meta.poster, meta.name, Modifier.fillMaxSize())
                            else Text(meta.name, fontSize = 16.sp, color = Mute, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
                        }
                    }) {
                        rating?.let { AgeRatingBox(it) }
                        if (guide.isNotEmpty()) AdvisoryBox(guide)
                        if (shownRatings.isNotEmpty()) RatingsBox(shownRatings, d.ratings)
                    }
                    // #923: everything else, fitted to the screen: the story gives up lines when room is short.
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // #631: the logo needs a real size to load; the name shows when there is none or it fails.
                        var logoFailed by remember(meta.logo) { mutableStateOf(false) }
                        TitleMark(onTitle, if (onTitle != null && extras.isEmpty()) Modifier.focusRequester(first) else Modifier) {
                            if (meta.logo != null && !logoFailed) {
                                ArtworkImage(meta.logo, meta.name, Modifier.height(54.dp).width(360.dp), contentScale = ContentScale.Fit,
                                    alignment = Alignment.CenterStart, onError = { logoFailed = true })
                            } else {
                                Text(meta.name, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text(TitleInfoLine.text(meta.type, d.episode?.released ?: meta.releaseInfo, meta.genres, meta.runtime, d.facts, maxGenres = 3),
                            fontSize = 16.sp, color = Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        d.episode?.let { ep ->
                            Text("S${ep.season} · E${ep.episode}" + ep.title.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        (d.episode?.overview?.takeIf { it.isNotBlank() } ?: meta.description)?.let {
                            Text(it, Modifier.fillMaxWidth(.9f).weight(1f, fill = false), fontSize = 15.sp, lineHeight = 22.sp, color = Fg.copy(alpha = .85f), maxLines = 5, overflow = TextOverflow.Ellipsis)
                        }
                        if (directors.isNotEmpty() || writers.isNotEmpty() || creators.isNotEmpty()) {
                            // #923: director, writer and creators share one line.
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                CrewLine(if (directors.size > 1) "Directors" else "Director", directors, accent, onPerson)
                                CrewLine(if (writers.size > 1) "Writers" else "Writer", writers, accent, onPerson)
                                CrewLine("Created by", creators, accent, onPerson)
                            }
                        }
                        // Actions; #622: no Play or Resume here, the details page has it.
                        if (extras.isNotEmpty()) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            extras.forEachIndexed { i, it -> SheetButton(it.label, it.icon, enabled = it.enabled, onClick = it.onClick,
                                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) }
                        }
                        // #929: Top cast above More like this, as in the chosen layout, sized so the page still
                        // fits on one screen (the story above gives up lines when room is short).
                        if (allCast.isNotEmpty()) Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SheetHeading("Top cast")
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(allCast.size, key = { "${allCast[it].name}|$it" }) { i -> CastFace(allCast[i]) { onPerson(allCast[i]) } }
                            }
                        }
                        if (moreLikeThis.isNotEmpty()) Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SheetHeading("More like this")
                            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(moreLikeThis.size, key = { moreLikeThis[it].mediaKey() }) { i -> SheetPoster(moreLikeThis[i]) { onOpen(moreLikeThis[i]) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** #923: the widest the poster column gets. */
private val SIDE_WIDTH = 230.dp
private val SIDE_GAP = 10.dp

/**
 * #923: the poster (first child) above the fact cards (the rest), all one width. The width is the
 * widest that lets the 2:3 poster and every card fit the height, up to [SIDE_WIDTH].
 */
@Composable
private fun PosterAndFacts(modifier: Modifier, poster: @Composable () -> Unit, cards: @Composable () -> Unit) {
    // #930: the cards are laid out at each width tried, so their real heights (titles that wrap,
    // long guides) decide the width; the column never runs off the screen.
    androidx.compose.ui.layout.SubcomposeLayout(modifier) { constraints ->
        val gap = SIDE_GAP.roundToPx()
        val maxHeight = constraints.maxHeight
        val widest = SIDE_WIDTH.roundToPx()
        val narrowest = MIN_SIDE.roundToPx()
        val step = 10.dp.roundToPx()
        var width = widest
        var placed: List<androidx.compose.ui.layout.Placeable>
        while (true) {
            placed = subcompose("cards-$width", cards).map { it.measure(androidx.compose.ui.unit.Constraints(minWidth = width, maxWidth = width)) }
            val cardsHeight = placed.sumOf { it.height + gap }
            if (width * 3 / 2 + cardsHeight <= maxHeight || width <= narrowest) break
            width = maxOf(narrowest, minOf(width - step, (maxHeight - cardsHeight).coerceAtLeast(0) * 2 / 3))
        }
        // At the narrowest the poster gives up height rather than push the cards off the screen.
        val posterHeight = minOf(width * 3 / 2, (maxHeight - placed.sumOf { it.height + gap }).coerceAtLeast(0))
        val posterPlaceable = subcompose("poster", poster).first().measure(androidx.compose.ui.unit.Constraints.fixed(width, posterHeight))
        layout(width, maxHeight) {
            var y = 0
            posterPlaceable.place(0, y); y += posterPlaceable.height + gap
            placed.forEach { it.place(0, y); y += it.height + gap }
        }
    }
}
private val MIN_SIDE = 140.dp

/** #922: the title's ratings in a card that matches the age rating and parents guide. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RatingsBox(sources: List<RatingSource>, ratings: Map<String, String>, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Fg.copy(alpha = .06f)).border(1.dp, Fg.copy(alpha = .12f), RoundedCornerShape(16.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("RATING", fontSize = 12.sp, color = Mute, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sources.forEach { src ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "${src.label} ${ratings[src.id]}" }) {
                        RatingIcon(src)
                        Text(ratings[src.id].orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
    }
}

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
        // #923: the roles share one line, so each shows its first two names.
        Text(label, fontSize = 13.sp, color = Mute, fontWeight = FontWeight.SemiBold)
        people.take(2).forEach { p -> SheetPill(p.name, accent) { onPerson(p) } }
    }
}

/** #636: the logo or name, which opens About the series when [onClick] is set. */
@Composable
private fun TitleMark(onClick: (() -> Unit)?, modifier: Modifier, content: @Composable () -> Unit) {
    if (onClick == null) { content(); return }
    // #923: no outline round the logo; a soft wash shows it has focus.
    Focusable(onClick, modifier, radius = TvTokens.Shape.Card, container = Color.Transparent, focusedContainer = Fg.copy(alpha = .1f),
        outline = false, focusedScale = TvTokens.Focus.Control) {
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
    // #929/#930: sized so the cast and More like this fit stacked on one screen.
    Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
        // #930: as large as fits under the cast; the story above gives up lines when room is short.
        Box(Modifier.width(72.dp).height(108.dp).background(PanelHi), contentAlignment = Alignment.Center) {
            if (m.poster != null) ArtworkImage(m.poster, m.name, Modifier.fillMaxSize())
            else Text(m.name, fontSize = 12.sp, color = Mute, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(6.dp))
        }
    }
}
