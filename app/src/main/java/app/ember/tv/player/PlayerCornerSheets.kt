package app.ember.tv.player

import app.ember.tv.ui.TvTokens
import androidx.compose.ui.res.stringResource
import app.ember.tv.R
import app.ember.tv.ui.isEmberX
import app.ember.tv.ui.EmberXColors
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import app.ember.tv.ui.navigationGlass
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.Wash
import app.ember.tv.ui.PillColor
import app.ember.tv.ui.OnPillColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Forward30
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.lazy.rememberLazyListState
import app.ember.tv.ui.guardOpeningPress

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
    if (row != null) {
        SheetChoices(row) { open = null; back = row.title; s.optionsTick++ }
        return
    }
    SheetTitle("Sound")
    LazyColumn(state = rememberLazyListState((on - 3).coerceAtLeast(0))) {
        if (tracks.isEmpty()) item("none") { SheetRow("No other sound tracks", first = back == null) { s.sheet = null } }
        itemsIndexed(tracks, key = { i, t -> "a$i:${t.first}" }) { i, (label, chosen) ->
            SheetRow(if (chosen) "✓  $label" else "     $label", first = back == null && i == on) { s.sheet = null; if (!chosen) a.pickAudio(i) }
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
            SheetRow(if (i == row.selected) "✓  $label" else "     $label", first = i == row.selected.coerceAtLeast(0)) { row.onPick(i); done() }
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
    SheetLine()
    LazyColumn(state = rememberLazyListState((on - 2).coerceAtLeast(0))) {
        item("style") { SubtitleStylePill(first = options.isEmpty()) { s.sheet = null; a.openMenu("options", "subtitles") } }
        itemsIndexed(options, key = { i, t -> "s$i:${t.first}" }) { i, (label, chosen) ->
            val row = rows?.get(i) ?: SubtitleRow(if (i == 0) "None" else label)
            SubtitleChoiceRow(row, chosen, first = i == on) { s.sheet = null; if (!chosen) a.pickSubtitle(i) }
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
