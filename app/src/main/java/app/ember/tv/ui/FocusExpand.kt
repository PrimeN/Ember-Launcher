package app.ember.tv.ui

import android.util.LruCache
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.data.Meta
import app.ember.tv.data.mediaKey
import app.ember.tv.trailer.YouTubeTrailers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * #919: true once focus has stayed on a card for [seconds], and false again as soon as it leaves.
 */
@Composable
internal fun rememberHeldFocus(focused: Boolean, seconds: Int, enabled: Boolean): Boolean {
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(focused, enabled, seconds) {
        held = false
        if (focused && enabled) { delay(seconds.coerceIn(1, 5) * 1000L); held = true }
    }
    return held && focused && enabled
}

/** #919: the widened poster: the title's backdrop with its name and a line of details, and its trailer when on. */
@Composable
internal fun WidenedPosterArt(meta: Meta, width: Dp, height: Dp, trailer: Boolean, onImage: (android.graphics.drawable.Drawable, String) -> Unit = { _, _ -> }) {
    Box(Modifier.fillMaxSize()) {
        LandscapeImage(meta, Modifier.fillMaxSize(), onImage = onImage)
        CardTrailer(meta, trailer, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Scrims.Strong)))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 8.dp, bottom = 8.dp)) {
            LandscapeTitle(meta, 15.sp, logoHeight = height * 0.3f, logoWidth = width * 0.6f)
            widenedDetails(meta)?.let {
                Text(it, fontSize = 12.sp, color = Color(0xFFDADCE0), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * #919: a grid's widened card, drawn over the posters beside the focused one without moving them. It takes
 * no room in the layout, so the grid and its focus order stay as they are.
 */
@Composable
internal fun WidenedOverlay(meta: Meta, width: Dp, height: Dp, wideWidth: Dp, towardsLeft: Boolean) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(TvTokens.Shape.Card.dp)
    val ring = Ring
    Box(Modifier.layout { measurable, _ ->
        val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(wideWidth.roundToPx(), height.roundToPx()))
        layout(0, 0) { placeable.place(if (towardsLeft) (width - wideWidth).roundToPx() else 0, 0) }
    }.clip(shape).border(3.dp, ring, shape).background(PanelHi)) {
        WidenedPosterArt(meta, wideWidth, height, trailer = true)
    }
}

/** Genre, year and IMDb rating, as many as the title has. */
internal fun widenedDetails(meta: Meta): String? = listOfNotNull(
    meta.genres?.firstOrNull()?.takeIf { it.isNotBlank() },
    meta.releaseInfo?.takeIf { it.isNotBlank() },
    meta.imdbRating?.takeIf { it.isNotBlank() && it != "0" && it != "0.0" }?.let { "IMDb $it" },
).takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** Trailers found per title, and their stream links, so coming back to a card doesn't look them up again. */
private object CardTrailers {
    private val NONE = Any()
    private val ids = LruCache<String, Any>(200)
    private val streams = LruCache<String, Any>(40)

    suspend fun streams(meta: Meta): YouTubeTrailers.Streams? {
        val key = meta.mediaKey()
        val id = ids.get(key) ?: (app.ember.tv.tracker.Tmdb.videos(meta.type == "movie", meta.tmdbId, meta.imdb)
            .firstOrNull()?.first ?: NONE).also { ids.put(key, it) }
        if (id !is String) return null
        val found = streams.get(id) ?: (runCatching { YouTubeTrailers.streams(id, maxHeight = 1080) }.getOrNull() ?: NONE)
            .also { streams.put(id, it) }
        return found as? YouTubeTrailers.Streams
    }
}

/**
 * #919: the title's trailer, playing over the card's backdrop once it starts; muted unless Trailer sound
 * is on. It shares the single preview decoder with collection covers, and it only plays while its
 * page is showing and Ember is in front. If no trailer is found or it can't play, the backdrop stays.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CardTrailer(meta: Meta, enabled: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val look = LocalCardTrailerSettings.current
    val play = enabled && look.on && app.ember.tv.tracker.Tmdb.available && collectionMotionActive() && !LocalReduceMotion.current
    val sound = look.sound
    val low = LocalRenderOptions.current.lowPower
    var ready by remember(meta.mediaKey(), play) { mutableStateOf(false) }
    val player by produceState<ExoPlayer?>(null, meta.mediaKey(), play, sound) {
        value = null
        if (!play) return@produceState
        val streams = CardTrailers.streams(meta) ?: return@produceState
        val instance = runCatching {
            ExoPlayer.Builder(context)
                .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1500, 8000, 750, 1500)
                    .setTargetBufferBytes(12 * 1024 * 1024).build()).build()
        }.getOrNull() ?: return@produceState
        try {
            val factory = DefaultMediaSourceFactory(DefaultHttpDataSource.Factory().setConnectTimeoutMs(5000).setReadTimeoutMs(8000))
            val video = factory.createMediaSource(MediaItem.fromUri(streams.videoUrl))
            val audio = streams.audioUrl
            instance.setMediaSource(if (sound && audio != null) MergingMediaSource(video, factory.createMediaSource(MediaItem.fromUri(audio))) else video)
            instance.volume = if (sound) 1f else 0f
            instance.trackSelectionParameters = instance.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !sound)
                .setMaxVideoSize(if (low) 1280 else 1920, if (low) 720 else 1080).build()
            instance.repeatMode = Player.REPEAT_MODE_ONE
            instance.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { ready = true }
                override fun onPlayerError(error: PlaybackException) { ready = false; instance.stop() }
            })
            CollectionPreviewOwner.claim(instance) // One preview decoder at a time.
            instance.prepare(); instance.playWhenReady = true
            value = instance
            awaitDispose { value = null; CollectionPreviewOwner.drop(instance) }
        } catch (e: CancellationException) { CollectionPreviewOwner.drop(instance); throw e }
        catch (_: Exception) { ready = false; value = null; CollectionPreviewOwner.drop(instance) }
    }
    player?.let { instance -> AndroidView(modifier = modifier.alpha(if (ready) 1f else 0f),
        factory = { LayoutInflater.from(it).inflate(R.layout.collection_hero_player, android.widget.FrameLayout(it), false) as PlayerView },
        update = { it.player = instance }, onRelease = { it.player = null }) }
}

/** #919: the Widen on focus settings, provided once for every card. */
internal data class CardExpandSettings(val widen: Boolean = false, val seconds: Int = 3, val on: Boolean = false, val sound: Boolean = false)
internal val LocalCardTrailerSettings = staticCompositionLocalOf { CardExpandSettings() }
/** #919: whether cards in this part of the screen may widen (Home and Discover rows). */
internal val LocalCardExpand = compositionLocalOf { false }
