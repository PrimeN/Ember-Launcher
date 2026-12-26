package app.ember.tv.ui

import androidx.compose.ui.res.stringResource
import app.ember.tv.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import app.ember.tv.discover.*
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** #244: the values the filter sliders step through, and each category's one-line summary. */
internal object FilterSteps {
    private val thisYear = java.time.LocalDate.now().year
    /** 0 means any year. */
    val years: List<Int> = (listOf(0) + (1920..1990 step 10) + listOf(1995) + (2000..thisYear)).distinct().sorted()
    /** Tenths of a TMDB score; 0 means any. */
    val minScore = listOf(0, 50, 55, 60, 65, 70, 75, 80, 85, 90)
    /** Tenths; 100 means no upper limit. */
    val maxScore = listOf(50, 60, 70, 80, 85, 90, 95, 100)
    val movieVotes = listOf(0, 50, 100, 200, 500, 1000, 2000, 5000, 10000)
    val showVotes = listOf(0, 50, 100, 200, 500, 1000, 2000)

    fun yearLabel(y: Int) = if (y == 0) "Any" else "$y"
    fun minLabel(t: Int) = if (t == 0) "Any" else "${t / 10}.${t % 10}+"
    fun maxLabel(t: Int) = if (t >= 100) "Any" else "Up to ${t / 10}.${t % 10}"
    fun votesLabel(v: Int) = if (v == 0) "Any" else "$v+"
    fun tenths(score: Double?) = score?.let { (it * 10).toInt() }

    /** The years in order, whichever end was set first. */
    fun ordered(from: Int?, to: Int?): Pair<Int?, Int?> = if (from != null && to != null && from > to) to to from else from to to

    fun yearSummary(q: ExploreQuery) = when {
        q.fromYear == null && q.toYear == null -> "Any year"
        q.fromYear != null && q.fromYear == q.toYear -> "${q.fromYear}"
        q.toYear == null -> "${q.fromYear} onward"
        q.fromYear == null -> "Up to ${q.toYear}"
        else -> "${q.fromYear}–${q.toYear}"
    }
    fun scoreSummary(q: ExploreQuery) = when {
        q.minRating == null -> "Any score"
        else -> "${q.minRating}+"
    }
    fun names(refs: List<ExploreRef>, none: String) = if (refs.isEmpty()) none else refs.joinToString(", ") { it.name }
    /** #927 */
    fun moreSummary(q: ExploreQuery) = listOfNotNull(q.originalLanguage?.let { app.ember.tv.discover.ExploreLanguages.label(it) },
        "No shorts".takeIf { q.skipShorts }, "No indie".takeIf { q.skipIndie }, "Reviewed".takeIf { q.needReviews })
        .joinToString(", ").ifEmpty { "Any language" }
}

/**
 * Discover's filters (#244): categories on the left with what each is set to, the chosen category's
 * controls on the right, and one Show results button. Years, scores and votes are sliders.
 */
@Composable
internal fun ExploreFilters(initial: ExploreQuery, region: String, repository: ExploreRepository,
    onApply: (ExploreQuery) -> Unit, onClose: () -> Unit,
    searchTools: (@Composable ColumnScope.() -> Unit)? = null) {
    var draft by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf("Genre") }
    var picker by remember { mutableStateOf<String?>(null) }
    // Reset all also starts the Year pane's own mode (Any, One, Between) over.
    var resets by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    val categories = buildList {
        add(Triple("Genre", androidx.compose.material.icons.Icons.Outlined.Category, ExploreGenres.selected(draft).joinToString(", ") { it.label }.ifEmpty { "Any genre" }))
        add(Triple("Year", androidx.compose.material.icons.Icons.Outlined.CalendarMonth, FilterSteps.yearSummary(draft)))
        add(Triple("Score", androidx.compose.material.icons.Icons.Outlined.StarOutline, FilterSteps.scoreSummary(draft)))
        add(Triple("Streaming", androidx.compose.material.icons.Icons.Outlined.LiveTv, FilterSteps.names(draft.providers, "Any service")))
        add(Triple("Actors", androidx.compose.material.icons.Icons.Outlined.Person, FilterSteps.names(draft.actors, "Anyone")))
        add(Triple("Directors", androidx.compose.material.icons.Icons.Outlined.Movie, FilterSteps.names(draft.directors, "Anyone")))
        add(Triple("Studios", androidx.compose.material.icons.Icons.Outlined.Business, FilterSteps.names(draft.companies, "Any studio")))
        add(Triple("Awards", androidx.compose.material.icons.Icons.Outlined.EmojiEvents, if (draft.oscars == OscarMode.ANY) "Any awards" else AwardBodies.label(draft)))
        // #927
        add(Triple("Language & more", androidx.compose.material.icons.Icons.Outlined.Translate, FilterSteps.moreSummary(draft)))
        if (searchTools != null) add(Triple("Search tools", androidx.compose.material.icons.Icons.Outlined.Tune, "Save, load, refresh"))
    }
    val active = exploreTags(draft).size
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogMotion()
        KeyboardResizesDialog()
        CompositionLocalProvider(LocalFloating provides true, LocalFocusScene provides null) {
            BoxWithConstraints(Modifier.fillMaxSize().guardOpeningPress()) {
                Column(Modifier.align(Alignment.CenterEnd).padding(12.dp).width(minOf(960.dp, maxWidth)).fillMaxHeight()
                    .floatingPanelSurface().padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.search_filters_button), color = Fg, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                        // #251: the title type lives here only.
                        KindSegments(draft.kind) { k -> draft = FilterLook.withKind(draft, k) }
                        Spacer(Modifier.weight(1f))
                        DialogClose(onClose)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Moving down the list shows each category's controls; right goes into them.
                        // #486: a narrow rail (it only names each filter) and more room for the choices.
                        Column(Modifier.width(196.dp).fillMaxHeight().verticalScroll(rememberMenuScrollState()).padding(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            categories.forEachIndexed { i, (name, icon, summary) ->
                                FilterRailItem(name, summary, icon, selected = current == name,
                                    set = name != "Search tools" && exploreTags(draft).isNotEmpty() && summary !in FilterRail.unset,
                                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier, onFocus = { current = name }) { current = name }
                            }
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Fg.copy(alpha = .08f)))
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberMenuScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(current, color = Fg, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                            when (current) {
                                "Genre" -> {
                                    GenreTiles(draft) { key -> draft = draft.copy(genres = if (key in draft.genres) draft.genres - key else draft.genres + key) }
                                    if (draft.genres.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(stringResource(R.string.tx_titles_must_have), color = Mute, fontSize = 14.sp)
                                        Chip("Any of these", !draft.allGenres) { draft = draft.copy(allGenres = false) }
                                        Chip("All of these", draft.allGenres) { draft = draft.copy(allGenres = true) }
                                    }
                                    if (draft.genres.isNotEmpty()) Chip("Clear genres") { draft = draft.copy(genres = emptySet(), allGenres = false) }
                                    Hint("Genres follow the movie or show catalog; some exist for only one type.")
                                }
                                "Year" -> {
                                    key(resets) { YearPane(draft) { draft = it } }
                                }
                                "Score" -> {
                                    ButtonRow {
                                        Chip("Any", draft.minRating == null && draft.maxRating == null) { draft = draft.copy(minRating = null, maxRating = null) }
                                        listOf(6.0, 7.0, 7.5, 8.0).forEach { m -> Chip("$m+", draft.minRating == m && draft.maxRating == null) { draft = draft.copy(minRating = m, maxRating = null) } }
                                    }
                                    // #558: a minimum only, for the score and for the votes.
                                    StepSlider("At least", FilterSteps.minScore, FilterSteps.tenths(draft.minRating) ?: 0, FilterSteps::minLabel, width = 520.dp) { t ->
                                        draft = draft.copy(minRating = t.takeIf { it > 0 }?.div(10.0), maxRating = null)
                                    }
                                    Text(stringResource(R.string.tx_votes_needed_for_highest_rated), color = Fg, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    StepSlider("At least", FilterSteps.movieVotes, FilterSteps.movieVotes.lastOrNull { it <= draft.minMovieVotes } ?: 0, FilterSteps::votesLabel, width = 520.dp) {
                                        draft = draft.copy(minMovieVotes = it, minTvVotes = it)
                                    }
                                    Hint("TMDB audience score out of 10. Vote minimums keep tiny samples from leading Highest rated.")
                                }
                                "Streaming" -> {
                                    SelectedRefs(draft.providers) { id -> draft = draft.copy(providers = draft.providers.filterNot { it.id == id }) }
                                    Chip("Choose services") { picker = "Services" }
                                    ToggleRow("Include rent and buy", "Off: subscription, free and ad-supported only.", draft.includeRentBuy) {
                                        draft = draft.copy(includeRentBuy = !draft.includeRentBuy)
                                    }
                                    Hint("Availability in $region from JustWatch via TMDB. Change the country in ${SettingsTab.STREAMING.path}.")
                                }
                                "Language & more" -> {
                                    Text("Original language", color = Fg, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    ButtonRow {
                                        Chip("Any", draft.originalLanguage == null) { draft = draft.copy(originalLanguage = null) }
                                        app.ember.tv.discover.ExploreLanguages.codes.forEach { code ->
                                            Chip(app.ember.tv.discover.ExploreLanguages.label(code), draft.originalLanguage == code) { draft = draft.copy(originalLanguage = code) }
                                        }
                                    }
                                    ToggleRow("Leave out shorts", "Movies under ${ExploreQuery.FEATURE_MINUTES} minutes.", draft.skipShorts) { draft = draft.copy(skipShorts = !draft.skipShorts) }
                                    ToggleRow("Leave out indie films", "Titles TMDB tags as independent films.", draft.skipIndie) { draft = draft.copy(skipIndie = !draft.skipIndie) }
                                    ToggleRow("Reviewed only", "Leaves out titles with fewer than ${ExploreQuery.REVIEWED} reviews on TMDB.", draft.needReviews) { draft = draft.copy(needReviews = !draft.needReviews) }
                                    Hint("The language a title was first made in, so dubbed versions don't count.")
                                }
                                "Actors" -> {
                                    SelectedRefs(draft.actors) { id -> draft = draft.copy(actors = draft.actors.filterNot { it.id == id }) }
                                    Chip("Find actors") { picker = "Actors" }
                                    Hint("Several actors match a title with any of them.")
                                }
                                "Directors" -> {
                                    SelectedRefs(draft.directors) { id -> draft = draft.copy(directors = draft.directors.filterNot { it.id == id }) }
                                    Chip("Find directors") { picker = "Directors" }
                                    Hint("Matches the Director credit; for shows, at least one episode.")
                                }
                                "Studios" -> {
                                    SelectedRefs(draft.companies) { id -> draft = draft.copy(companies = draft.companies.filterNot { it.id == id }) }
                                    Chip("Find studios") { picker = "Studios" }
                                    Hint("Choose exact companies, such as DreamWorks Animation or DreamWorks Pictures.")
                                }
                                "Awards" -> {
                                    // #252: each award as a picture tile; then winners or nominees too.
                                    AwardTiles(draft) { key -> draft = FilterLook.withAward(draft, key) }
                                    if (draft.oscars != OscarMode.ANY) {
                                        val body = AwardBodies.of(draft.award)
                                        Segments(listOf("Winners", "Winners & nominees"), if (draft.oscars == OscarMode.NOMINATED) 1 else 0) { i ->
                                            draft = draft.copy(oscars = if (i == 1) OscarMode.NOMINATED else OscarMode.WIN)
                                        }
                                        body.best?.let { (_, name) -> ToggleRow("$name only", "Off includes any ${body.short} category.", draft.bestPicture) {
                                            draft = draft.copy(bestPicture = !draft.bestPicture)
                                        } }
                                    }
                                    Hint("From Wikidata records; coverage may be incomplete. Film awards show movies, TV awards show series.")
                                }
                                "Search tools" -> searchTools?.invoke(this)
                            }
                        }
                    }
                    error?.let { Text(it, color = Fg, fontSize = 13.sp) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrimaryButton(if (active == 0) "Show results" else "Show results · $active ${if (active == 1) "filter" else "filters"}", Modifier.testTag("filters_apply")) {
                            val (from, to) = FilterSteps.ordered(draft.fromYear, draft.toYear)
                            val value = draft.copy(fromYear = from, toYear = to,
                                allGenres = draft.allGenres && draft.genres.size > 1, bestPicture = draft.bestPicture && draft.oscars != OscarMode.ANY, maxRating = null)
                            error = value.error()
                            if (error == null) onApply(value)
                        }
                        Chip("Reset all") { draft = ExploreQuery(sort = draft.sort); error = null; resets++ }
                        Spacer(Modifier.weight(1f))
                        Text(stringResource(R.string.tx_every_category_must_match_within_one), color = Mute, fontSize = 12.sp)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    }
    picker?.let { type ->
        val selected = when (type) { "Services" -> draft.providers; "Actors" -> draft.actors; "Directors" -> draft.directors; else -> draft.companies }
        ExplorePicker(type, selected, repository, region, onSelect = { ref ->
            val next = if (selected.any { it.id == ref.id }) selected.filterNot { it.id == ref.id } else selected + ref
            draft = when (type) {
                "Services" -> draft.copy(providers = next.take(12))
                "Actors" -> draft.copy(actors = next.take(8))
                "Directors" -> draft.copy(directors = next.take(8))
                else -> draft.copy(companies = next.take(12))
            }
        }, onClose = { picker = null })
    }
}

@Composable
private fun Hint(text: String) = Text(text, color = Mute, fontSize = 12.sp)

/** One category on the left: its icon, name and current value; a dot when it filters. */
@Composable
private fun FilterRailItem(name: String, summary: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, set: Boolean,
    modifier: Modifier = Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val accent = androidx.tv.material3.MaterialTheme.colorScheme.primary
    Focusable(onClick = onClick, modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        radius = TvTokens.Shape.Control, container = if (selected) WashHi else Color.Transparent, focusedContainer = PillColor, focusedContent = OnPillColor,
        outline = false, focusedScale = TvTokens.Focus.Inline) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MaterialGlyph(icon, if (set) accent else androidx.tv.material3.LocalContentColor.current.copy(alpha = .8f), 18.dp)
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(summary, fontSize = 12.sp, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = .65f), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (set) Box(Modifier.size(8.dp).background(accent, RoundedCornerShape(50)))
        }
    }
}

/** What a category's summary says when it does not filter. */
internal object FilterRail { val unset = setOf("Any genre", "Any year", "Any score", "Any service", "Anyone", "Any studio", "Any awards", "Any language") }

/** The panel's main action: filled with the accent colour. */
@Composable
internal fun PrimaryButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val accent = androidx.tv.material3.MaterialTheme.colorScheme.primary
    Focusable(onClick = onClick, modifier = modifier, radius = TvTokens.Shape.Pill, container = accent, focusedContainer = PillColor, focusedContent = OnPillColor,
        outline = false, focusedScale = TvTokens.Focus.Control) {
        Text(label, Modifier.padding(horizontal = 22.dp, vertical = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            color = if (androidx.tv.material3.LocalContentColor.current == OnPillColor) OnPillColor else androidx.tv.material3.MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun SelectedRefs(refs: List<ExploreRef>, onRemove: (Long) -> Unit) {
    if (refs.isEmpty()) Text(stringResource(R.string.tx_any), color = Mute, fontSize = 13.sp)
    else ButtonRow { refs.forEach { ref -> Chip("${ref.name} ×", true) { onRemove(ref.id) } } }
}
