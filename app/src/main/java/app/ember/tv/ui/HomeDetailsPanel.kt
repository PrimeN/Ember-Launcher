package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ember.tv.data.CollectionFolder
import app.ember.tv.data.MediaCollection
import app.ember.tv.data.Meta
import app.ember.tv.data.mediaKey
import coil.compose.AsyncImage
import coil.request.SuccessResult
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.tv.material3.Text

/** #699: what the details panel above the Home rows shows. */
internal sealed interface HomePanelSubject {
    val key: String
    data class Title(val meta: Meta) : HomePanelSubject { override val key get() = "t:" + meta.mediaKey() }
    data class Folder(val folder: CollectionFolder, val collection: MediaCollection) : HomePanelSubject { override val key get() = "f:" + collection.id + ":" + folder.id }
}

/** The artwork runs under the menu while the text belongs to the Home content. */
internal class HomePanelBackdrop {
    var subject by mutableStateOf<HomePanelSubject?>(null)
    var shownSubject by mutableStateOf<HomePanelSubject?>(null)
    var bottomPx by androidx.compose.runtime.mutableFloatStateOf(0f)
}

private data class HomePanelFrame(val subject: HomePanelSubject, val artwork: ReadyArtwork = ReadyArtwork(null, null))

private fun panelArtworkUrl(subject: HomePanelSubject): String? = when (subject) {
    is HomePanelSubject.Title -> subject.meta.background ?: subject.meta.poster
    is HomePanelSubject.Folder -> subject.folder.heroBackdropUrl ?: subject.collection.backdropImageUrl ?: subject.folder.coverImageUrl
}

@Composable
internal fun HomePanelArt(backdrop: HomePanelBackdrop, modifier: Modifier = Modifier) {
    val subject = backdrop.subject ?: return
    val latestSubject by rememberUpdatedState(subject)
    val page = Ink
    val url = panelArtworkUrl(subject)?.takeIf(String::isNotBlank)
    val options = LocalRenderOptions.current
    val context = LocalContext.current
    DisposableEffect(backdrop) { onDispose { backdrop.shownSubject = null } }
    BoxWithConstraints(modifier.background(page)) {
        val size = with(LocalDensity.current) { options.heroSize((maxWidth * .64f).roundToPx(), maxHeight.roundToPx()) }
        var ready by remember(backdrop) { mutableStateOf<HomePanelFrame?>(null) }
        LaunchedEffect(backdrop, context, subject.key, url, size, options) {
            if (url == null) {
                ready = HomePanelFrame(latestSubject)
                return@LaunchedEffect
            }
            val startedAt = android.os.SystemClock.elapsedRealtime()
            coroutineScope {
                val revealText = launch {
                    delay(500)
                    // Keep a usable image on a same-title refresh. On a new title, clear old art.
                    if (ready?.subject?.key != subject.key) ready = HomePanelFrame(latestSubject)
                }
                val result = HeroImages.loader(context).execute(heroRequest(context, url, size, options)) as? SuccessResult
                revealText.cancelAndJoin()
                ensureActive()
                if (result != null) {
                    ready = HomePanelFrame(latestSubject, ReadyArtwork(null, result.drawable, source = url,
                        loadElapsedMs = android.os.SystemClock.elapsedRealtime() - startedAt))
                } else if (ready?.subject?.key != subject.key) {
                    ready = HomePanelFrame(latestSubject)
                }
            }
        }
        ready?.let { frame ->
            val target = if (frame.subject.key == subject.key) frame.copy(subject = subject) else frame
            ReadyPictureFade(target,
                crossfade = PolishMotion.duration(TvTokens.Motion.Hero, options, LocalReduceMotion.current) > 0,
                artwork = { it.artwork }, identity = { it.subject.key },
                onPresented = { backdrop.shownSubject = it.subject },
                presentDominantLayer = true,
            ) { picture ->
                Box(Modifier.fillMaxSize()) {
                    picture.artwork.drawable?.let {
                        DecodedHeroImage(it, Modifier.align(Alignment.TopEnd).fillMaxWidth(.64f).fillMaxHeight(),
                            ContentScale.Crop, Alignment.TopCenter)
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to page, .36f to page,
            .6f to page.copy(alpha = .55f), .8f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.7f to Color.Transparent, 1f to page)))
    }
}

/** #699: the panel's words; its artwork is [HomePanelArt], behind the page. */
@Composable
internal fun HomeDetailsPanel(subject: HomePanelSubject, modifier: Modifier = Modifier) {
    Box(modifier.sceneEnter(subject.key, panel = true)) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.46f).padding(start = TvTokens.Space.Page.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (val s = subject) {
                is HomePanelSubject.Title -> {
                    val m = s.meta
                    HeroTitle(m, Modifier.fillMaxWidth(.85f), logoHeight = 80.dp, top = true)
                    // #703: Continue watching says which episode and how long is left.
                    resumeLine(m)?.let { Text(it, color = Fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    val line = TitleInfoLine.parts(m.type, m.releaseInfo, m.genres, m.runtime)
                    if (line.isNotEmpty()) Text(line.joinToString("  •  "), color = Fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val rating = m.ageRating?.trim()?.takeIf { it.isNotEmpty() }
                    val imdb = m.imdbRating?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
                    if (rating != null || imdb != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        rating?.let { Text(it, color = Fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.border(1.dp, Fg, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp)) }
                        imdb?.let { Text("IMDb $it", color = Fg, fontSize = 14.sp) }
                    }
                    m.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = Fg.copy(alpha = .86f), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                is HomePanelSubject.Folder -> {
                    if (s.folder.titleLogoUrl != null) AsyncImage(s.folder.titleLogoUrl, s.folder.title, contentScale = ContentScale.Fit,
                        alignment = Alignment.TopStart, modifier = Modifier.height(80.dp).fillMaxWidth(.85f))
                    else Text(s.folder.title.ifBlank { s.collection.title }, color = Fg, fontSize = 32.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // #716: what the folder is made of, and its description when a collection pack brought one.
                    val sources = s.folder.allSources
                    Text(listOfNotNull("Collection  •  " + s.collection.title,
                        sources.size.takeIf { it > 0 }?.let { if (it == 1) "1 source" else "$it sources" }).joinToString("  •  "),
                        color = Fg, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    folderSourceNames(s.folder).takeIf { it.isNotEmpty() }?.let {
                        Text("From " + it.joinToString(", "), color = Mute, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    folderDescription(s.folder)?.let {
                        Text(it, color = Fg.copy(alpha = .86f), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** #703: "S1 E1 · 1h 1m left" for a title you're part way through; null otherwise. */
internal fun resumeLine(m: Meta): String? {
    val progress = m.progress?.takeIf { it > .01f && it < .99f } ?: return null
    val episode = if (m.season != null && m.episode != null) "S${m.season} E${m.episode}" else null
    val left = runtimeMinutes(m.runtime)?.let { total ->
        val mins = (total * (1f - progress)).toInt().coerceAtLeast(1)
        (if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m") + " left"
    }
    return listOfNotNull(episode, left).joinToString("  •  ").ifBlank { null }
}

/** Minutes in a runtime like "1h 49m", "1h49min", "110 min" or "45m". */
internal fun runtimeMinutes(runtime: String?): Int? {
    val r = runtime?.lowercase() ?: return null
    val hours = Regex("""(\d+)\s*h""").find(r)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val minutes = Regex("""(\d+)\s*m""").find(r)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return (hours * 60 + minutes).takeIf { it > 0 }
}

/** #716: a folder's own description, when the collection pack it came from had one. */
internal fun folderDescription(folder: CollectionFolder): String? =
    listOf("description", "overview", "subtitle").firstNotNullOfOrNull { key ->
        (folder.extensionFields[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf(String::isNotEmpty)
    }

/** #716: the names of a folder's sources (list titles, or the genre or catalogue they come from), up to three. */
internal fun folderSourceNames(folder: CollectionFolder): List<String> =
    folder.allSources.mapNotNull { it.title?.takeIf(String::isNotBlank) ?: it.genre?.takeIf(String::isNotBlank) ?: it.catalogId?.takeIf(String::isNotBlank) }
        .distinct().take(3)
