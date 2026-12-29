package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import app.ember.tv.data.GenreShelf
import app.ember.tv.data.Meta

/** #933: the Genres widget: a tile per genre; OK opens its top titles. */
@Composable
internal fun GenreShelfRow(tiles: List<GenreShelf.Tile>, look: String, onFocus: () -> Unit, open: (GenreShelf.Tile) -> Unit) {
    BleedLazyRow(Modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = bleedPadding(4.dp, glowRoom(12.dp))) {
        items(tiles, key = { it.key }) { tile -> GenreTile(tile, look, Modifier.onFocusGained(onFocus)) { open(tile) } }
    }
}

private fun Modifier.onFocusGained(action: () -> Unit) = onFocusChanged { if (it.hasFocus) action() }

/** #933: one genre: its top posters fanned out, or its icon over a blurred backdrop, with its name below. */
@Composable
internal fun GenreTile(tile: GenreShelf.Tile, look: String, modifier: Modifier = Modifier, width: Dp = GenreTileSize.WIDTH, onClick: () -> Unit) {
    val height = width * GenreTileSize.RATIO
    Focusable(onClick = onClick, modifier = modifier.semantics { contentDescription = "${tile.label}, top ${tile.items.size}" }, card = true,
        container = PanelHi, focusKey = "genre:${tile.key}") {
        Box(Modifier.width(width).height(height).clip(RoundedCornerShape(TvTokens.Shape.Card.dp))) {
            if (look == GenreShelf.ICON) GenreIconArt(tile, width) else GenreFanArt(tile.items, width, height)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to Scrims.Strong)))
            Text(tile.label, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center, maxLines = 2,
                overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
        }
    }
}

internal object GenreTileSize {
    val WIDTH = 150.dp
    const val RATIO = 1.32f
}

/** A: the genre's three top posters, the first in front, the next two turned out behind it. */
@Composable
private fun GenreFanArt(items: List<Meta>, width: Dp, height: Dp) {
    val pw = width * .48f; val ph = pw * 1.5f
    val top = height * .1f
    Box(Modifier.fillMaxSize().background(PanelHi)) {
        listOf(Triple(1, -9f, -width * .2f), Triple(2, 9f, width * .2f), Triple(0, 0f, 0.dp)).forEach { (i, angle, dx) ->
            items.getOrNull(i)?.let { meta ->
                PosterImage(meta, Modifier.align(Alignment.TopCenter).offset(x = dx, y = top + if (i == 0) 0.dp else 6.dp)
                    .rotate(angle).width(pw).height(ph).clip(RoundedCornerShape(6.dp)).background(Panel))
            }
        }
    }
}

/** #938: up to three posters fanned out, the first in front; collection folders made from their titles use it too. */
@Composable
internal fun PosterFan(posters: List<String>, width: Dp, height: Dp, description: String? = null) {
    val ph = minOf(height * .82f, width * .48f * 1.5f); val pw = ph / 1.5f
    Box(Modifier.fillMaxSize().background(PanelHi)) {
        listOf(Triple(1, -9f, -pw * .42f), Triple(2, 9f, pw * .42f), Triple(0, 0f, 0.dp)).forEach { (i, angle, dx) ->
            posters.getOrNull(i)?.let { url ->
                ArtworkImage(url, if (i == 0) description else null, Modifier.align(Alignment.Center).offset(x = dx, y = if (i == 0) 0.dp else 6.dp)
                    .rotate(angle).width(pw).height(ph).clip(RoundedCornerShape(6.dp)).background(Panel))
            }
        }
    }
}

/** C: the genre's icon over a blurred backdrop from its top title; its colour alone when there is none. */
@Composable
private fun GenreIconArt(tile: GenreShelf.Tile, width: Dp) {
    val tint = FilterLook.genreColor(tile.key)
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(tint.copy(alpha = .55f), Panel))), contentAlignment = Alignment.Center) {
        tile.items.firstOrNull { it.background != null }?.let { meta ->
            LandscapeImage(meta, Modifier.fillMaxSize().blur(14.dp))
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f)))
        }
        Box(Modifier.offset(y = -width * .08f)) { MaterialGlyph(FilterLook.genreIcon(tile.key), Color.White, width * .34f) }
    }
}

/** #933: a genre's top titles, full screen; Back closes it, and a title opened here comes back to it. */
@Composable
internal fun GenrePage(tile: GenreShelf.Tile, isSaved: (Meta) -> Boolean, close: () -> Unit, open: (Meta) -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        DialogMotion()
        CompositionLocalProvider(LocalContentColor provides Fg) {
            Box(Modifier.fillMaxSize().background(Ink)) {
                Column(Modifier.fillMaxSize().padding(horizontal = TvTokens.Space.Page.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MaterialGlyph(FilterLook.genreIcon(tile.key), FilterLook.genreColor(tile.key), 30.dp)
                        Text(tile.label, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Top ${tile.items.size} from your Home catalogs: titles on more of them come first.", fontSize = 14.sp, color = Mute)
                    Box(Modifier.fillMaxWidth().weight(1f).focusRequester(first).focusGroup()) {
                        TitleGrid(tile.items, isSaved = isSaved, onOpen = open, modifier = Modifier.fillMaxSize(), focusScope = "genre:${tile.key}")
                    }
                }
            }
        }
    }
    LaunchedEffect(tile.key) { withFrameNanos { }; runCatching { first.requestFocus() } }
}
