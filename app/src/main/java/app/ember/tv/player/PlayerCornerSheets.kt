package app.ember.tv.player

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.data.Episode
import app.ember.tv.ui.*
import app.ember.tv.ui.EmberXColors
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.OnPillColor
import app.ember.tv.ui.PillColor
import app.ember.tv.ui.TvTokens
import app.ember.tv.ui.Wash
import app.ember.tv.ui.guardOpeningPress
import app.ember.tv.ui.isEmberX
import app.ember.tv.ui.navigationGlass
import coil.compose.AsyncImage
import java.util.Date
import java.util.Locale

/** The sheets that open from the corner, over the hidden controls. */
internal val CORNER_SHEETS = setOf(SOUND_SHEET, SUBTITLE_SHEET, "episodes")

/** The subtitle menu's colour, shared by every corner sheet. */
internal val SheetColor = Color(0xF21D1E22)

/**
 * Sound, Subtitles and Episodes: a panel in the bottom-right corner, opened like the player's
 * settings menu, while the rest of the controls are hidden.
 */
@Composable
internal fun CornerSheet(s: ControlsState, a: ControlsActions) {
    val kind = s.sheet ?: return
    val shown = remember(kind) { MutableTransitionState(false).apply { targetState = true } }
    BoxWithConstraints(Modifier.fillMaxSize().guardOpeningPress().background(Color(0x40000000)), contentAlignment = Alignment.BottomEnd) {
        val height = maxHeight * .8f
        AnimatedVisibility(shown, enter = slideInVertically { it / 3 } + fadeIn()) {
            Column(
                Modifier.padding(end = 28.dp, bottom = 28.dp).width(if (kind == SUBTITLE_SHEET) 290.dp else 300.dp).heightIn(max = height)
                    .clip(RoundedCornerShape(24.dp)).background(SheetColor)
                    .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
                    .padding(vertical = 10.dp),
            ) {
                when (kind) {
                    SOUND_SHEET -> SoundSheet(s, a)
                    SUBTITLE_SHEET -> SubtitleSheet(s, a)
                    else -> EpisodeSheet(s, a)
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String) {
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 10.dp))
}

@Composable
private fun SheetLine() {
    Box(Modifier.padding(horizontal = 18.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = .12f)))
}

/** Sound: the tracks, a line, Dialogue boost, a line, Night listening. */
@Composable
private fun SoundSheet(s: ControlsState, a: ControlsActions) {
    val tracks = s.audioTracks
    val on = tracks.indexOfFirst { it.second }.coerceAtLeast(0)
    val rows = remember(s.optionsTick) { a.options("audio") }
    val dialogue = rows.firstOrNull { it.title == "Dialogue boost" }
    val night = rows.firstOrNull { it.title == "Night listening" }
    var open by remember { mutableStateOf<String?>(null) }
    var back by remember { mutableStateOf<String?>(null) }
    val row = listOfNotNull(dialogue, night).firstOrNull { it.title == open }
    DisposableEffect(row) {
        s.sheetBack = row?.let { r -> { open = null; back = r.title } }
        onDispose { s.sheetBack = null }
    }
    if (row != null) {
        SheetChoices(row) { open = null; back = row.title; s.optionsTick++ }
        return
    }
    SheetTitle("Sound")
    LazyColumn(state = rememberLazyListState((on - 3).coerceAtLeast(0))) {
        if (tracks.isEmpty()) item("none") { SheetRow("No other sound tracks", first = back == null) { s.sheet = null } }
        itemsIndexed(tracks, key = { i, t -> "a$i:${t.first}" }) { i, (label, chosen) ->
            ChoiceRow(label, chosen, first = back == null && i == on) { s.sheet = null; if (!chosen) a.pickAudio(i) }
        }
        if (dialogue != null) {
            item("line1") { SheetLine() }
            item("dialogue") { ValueRow(dialogue.title, dialogue.value, back == dialogue.title) { open = dialogue.title } }
        }
        if (night != null) {
            item("line2") { SheetLine() }
            item("night") { ValueRow(night.title, night.value, back == night.title) { open = night.title } }
        }
    }
}

/** One choice in a sheet; the one in use has a dot on the right. */
@Composable
private fun ChoiceRow(label: String, selected: Boolean, first: Boolean, pick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (first) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val fg = if (focused) Color(0xFF1F1F1F) else Color.White
    Row(
        Modifier.focusRequester(fr).fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(if (focused) PillFocus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) pick()
                ok
            }
            .semantics(mergeDescendants = true) { this.selected = selected; onClick { pick(); true } }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, fontSize = 13.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (selected) Box(Modifier.size(6.dp).clip(CircleShape).background(if (focused) Color(0xFF1F1F1F) else LocalPlayerAccent.current))
    }
}

/** A setting in a sheet: its name, and its value on the right. */
@Composable
private fun ValueRow(title: String, value: String, first: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (first) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val fg = if (focused) Color(0xFF1F1F1F) else Color.White
    Row(
        Modifier.focusRequester(fr).fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(if (focused) PillFocus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) onClick()
                ok
            }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontSize = 13.sp, color = fg, maxLines = 1, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.sp, color = if (focused) Color(0xFF555555) else Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The choices of one sound setting; the top row goes back to the list. */
@Composable
private fun SheetChoices(row: OptionRow, done: () -> Unit) {
    SheetTitle(row.title)
    LazyColumn(state = rememberLazyListState((row.selected - 3).coerceAtLeast(0))) {
        itemsIndexed(row.choices, key = { i, c -> "$i:$c" }) { i, label ->
            ChoiceRow(label, i == row.selected, first = i == row.selected.coerceAtLeast(0)) { row.onPick(i); done() }
        }
        row.note?.let { note ->
            item("note") { Text(note, fontSize = 12.sp, color = Soft, modifier = Modifier.padding(horizontal = 26.dp, vertical = 8.dp)) }
        }
        item("back") { SheetRow("← Back", onClick = done) }
    }
}

/** Subtitles: the style pill, then two-line rows. */
@Composable
private fun SubtitleSheet(s: ControlsState, a: ControlsActions) {
    val options = s.subtitleOptions
    val rows = s.subtitleRows.takeIf { it.size == options.size }
    val on = options.indexOfFirst { it.second }.coerceAtLeast(0)
    Text("SUBTITLES", fontSize = 13.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .7f), modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 10.dp))
    // #625: says what is loading or why a download could not be used, so a pick never just does nothing.
    s.subtitleStatus?.let { Text(it, fontSize = 12.sp, color = Color.White.copy(alpha = .7f), maxLines = 2, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) }
    SheetLine()
    LazyColumn(state = rememberLazyListState((on - 2).coerceAtLeast(0))) {
        item("style") { SubtitleStylePill(first = options.isEmpty()) { s.sheet = null; a.openMenu("options", "subtitles") } }
        s.subtitleNext?.let { lang -> item("next") {
            SubtitleStylePill(label = "Wrong subtitles? Try another $lang one", icon = Icons.Outlined.Autorenew) { s.sheet = null; a.nextSubtitle() }
        } }
        itemsIndexed(options, key = { i, t -> "s$i:${t.first}" }) { i, (label, chosen) ->
            if (rows != null) SubtitleChoiceRow(rows[i], chosen, first = i == on) { s.sheet = null; if (!chosen) a.pickSubtitle(i) }
            else ChoiceRow(label, chosen, first = i == on) { s.sheet = null; if (!chosen) a.pickSubtitle(i) }
        }
    }
}

@Composable
private fun EpisodeSheet(s: ControlsState, a: ControlsActions) {
    SheetTitle("Episodes")
    LazyColumn {
        itemsIndexed(s.nextEpisodes) { index, episode ->
            SheetRow("S${episode.season} · E${episode.episode}  ${episode.title}", first = index == 0) { s.sheet = null; a.playEpisode(index) }
        }
    }
}
