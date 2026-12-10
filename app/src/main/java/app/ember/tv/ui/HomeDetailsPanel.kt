package app.ember.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ember.tv.data.CollectionFolder
import app.ember.tv.data.MediaCollection
import app.ember.tv.data.Meta
import app.ember.tv.data.mediaKey
import coil.compose.AsyncImage
import androidx.tv.material3.Text

/** #699: what the details panel above the Home rows shows. */
internal sealed interface HomePanelSubject {
    val key: String
    data class Title(val meta: Meta) : HomePanelSubject { override val key get() = "t:" + meta.mediaKey() }
    data class Folder(val folder: CollectionFolder, val collection: MediaCollection) : HomePanelSubject { override val key get() = "f:" + collection.id + ":" + folder.id }
}

/**
 * #699: the top half of Home once past the banner, as NuvioTV's Modern home: the focused title's artwork
 * on the right fading into the page, and its logo, details and story on the left.
 */
@Composable
internal fun HomeDetailsPanel(subject: HomePanelSubject, modifier: Modifier = Modifier) {
    val page = Ink
    Box(modifier.background(page)) {
        Crossfade(subject, label = "home-panel") { s ->
            Box(Modifier.fillMaxSize()) {
                val meta = (s as? HomePanelSubject.Title)?.meta
                val decorated = meta?.let { rememberHeroDecoration(it) }
                val art = when (s) {
                    is HomePanelSubject.Title -> decorated?.backgrounds?.firstOrNull() ?: s.meta.background ?: s.meta.poster
                    is HomePanelSubject.Folder -> s.folder.heroBackdropUrl ?: s.collection.backdropImageUrl ?: s.folder.coverImageUrl
                }
                art?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(.64f).fillMaxHeight()) }
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to page, .36f to page, .6f to page.copy(alpha = .55f), .8f to Color.Transparent)))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(.62f to Color.Transparent, 1f to page)))
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.46f).padding(start = TvTokens.Space.Page.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (s) {
                        is HomePanelSubject.Title -> {
                            val m = decorated?.applyTo(s.meta) ?: s.meta
                            HeroTitle(m, Modifier.fillMaxWidth(.85f), logoHeight = 80.dp, top = true)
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
                            Text("Collection  •  " + s.collection.title, color = Mute, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
