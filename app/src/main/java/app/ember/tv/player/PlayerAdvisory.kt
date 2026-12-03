package app.ember.tv.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Text
import kotlinx.coroutines.launch

/**
 * #562: IMDb's parents guide in the top-left corner when a movie or episode starts playing, like
 * Nuvio: a line in the accent colour, then each concern with its most-voted level, strongest first.
 * It stays about five seconds, and steps aside while the controls or a menu are open.
 */
@Composable
internal fun ParentalAdvisory(s: ControlsState) {
    val shown = s.advisoryShown && s.advisory.isNotEmpty() && !s.visible && s.menu == null && s.sheet == null
    // #563: its six seconds count only while it's on screen, not while the controls cover its turn.
    androidx.compose.runtime.LaunchedEffect(shown) {
        if (shown) { kotlinx.coroutines.delay(6_000); s.advisoryShown = false }
    }
    Box(Modifier.fillMaxSize().padding(start = 48.dp, top = 36.dp), contentAlignment = Alignment.TopStart) {
        AnimatedVisibility(shown,
            enter = fadeIn(tween(300)) + expandVertically(tween(400, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
            exit = fadeOut(tween(300)) + shrinkVertically(tween(300, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top)) {
            Row(Modifier.height(IntrinsicSize.Min).semantics {
                contentDescription = "Parental advisory: " + s.advisory.joinToString(", ") { "${it.category} ${it.severity}" }
            }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(LocalPlayerAccent.current, RoundedCornerShape(2.dp)))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // #566: IMDb's guide for a show covers the whole series, not this episode.
                    if (s.advisorySeries) Text("SERIES", fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .62f))
                    s.advisory.take(5).forEach { e ->
                        Text(buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) { append(e.category) }
                            append("  ")
                            withStyle(SpanStyle(color = Color.White.copy(alpha = .62f))) { append(e.severity) }
                        }, fontSize = 15.sp, style = androidx.tv.material3.MaterialTheme.typography.bodyMedium.copy(
                            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = .8f), blurRadius = 6f)))
                    }
                }
            }
        }
    }
}

/** #562: reads the parents guide for a movie or episode as it starts; live TV and trailers have none. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.loadAdvisory() {
    handler.removeCallbacks(hideAdvisory)
    controls.advisory = emptyList(); controls.advisoryShown = false; advisoryDone = false
    controls.advisorySeries = item.kind != app.ember.tv.tracker.Kind.MOVIE
    if (live || trailer || !config.parentalAdvisory) return
    val imdb = item.imdbId?.substringBefore(':')?.takeIf { it.startsWith("tt") } ?: return
    lifecycleScope.launch {
        val guide = app.ember.tv.tracker.ParentsGuide.load(imdb).orEmpty()
        if (item.imdbId?.substringBefore(':') != imdb) return@launch
        controls.advisory = guide
        if (player?.isPlaying == true) showAdvisory()
    }
}

/** #562: once per video, the first time it plays with the guide loaded. */
internal fun PlayerActivity.showAdvisory() {
    if (advisoryDone || controls.advisory.isEmpty()) return
    advisoryDone = true
    controls.advisoryShown = true
}
