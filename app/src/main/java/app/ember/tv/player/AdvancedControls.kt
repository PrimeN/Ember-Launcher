package app.ember.tv.player

import app.ember.tv.ui.TvTokens

import androidx.compose.ui.res.stringResource
import app.ember.tv.R
import app.ember.tv.ui.isEmberX
import app.ember.tv.ui.EmberXColors
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material.icons.outlined.Replay30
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.data.Episode
import coil.compose.AsyncImage
import java.util.Locale

/**
 * State of the advanced player controls (Settings > Player > Player look: Advanced). Kept up to
 * date by PlayerActivity; read by [AdvancedControls].
 */
class ControlsState {
    var fileQueueLabel by mutableStateOf<String?>(null)
    var fileQueueNext by mutableStateOf(false)
    var localUri by mutableStateOf<String?>(null)
    var visible by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var playbackSpeed by mutableFloatStateOf(1f)
    /** Control to restore after closing a modal player menu. */
    var returnControl by mutableStateOf<String?>(null)
    var overlayHeightDp by mutableFloatStateOf(140f)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)
    var title by mutableStateOf("")
    var details by mutableStateOf<PlayerDetails?>(null)
    var seasonEpisode by mutableStateOf<String?>(null)
    var nextEpisodes by mutableStateOf<List<Episode>>(emptyList())
    /** Which side sheet is open: null, "info", "audio", "episodes". */
    var sheet by mutableStateOf<String?>(null)
    /** #541: set while a sheet shows one setting's choices; Back runs it to return to the sheet's list. */
    var sheetBack: (() -> Unit)? = null
    var audioTracks by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    /** Changes whenever the controls are shown again, so focus returns to Play. */
    var shownAt by mutableLongStateOf(0L)
    var seekPreview by mutableFloatStateOf(-1f)
    /** Subtitle choices for the Subtitles sheet: label and whether it is the one in use. */
    var subtitleOptions by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
    /** #474: what each subtitle choice is, for the two-line rows; same order as [subtitleOptions]. */
    var subtitleRows by mutableStateOf<List<SubtitleRow>>(emptyList())
    /** #580: the language "Wrong subtitles?" can try another subtitle in; null hides it. */
    var subtitleNext by mutableStateOf<String?>(null)
    /** #625: Loading…, what is showing, or why a download could not be used. */
    var subtitleStatus by mutableStateOf<String?>(null)
    /** Current subtitle timing shift, in ms. */
    var subtitleShift by mutableLongStateOf(0L)
    /** "Skip intro" / "Skip recap" / "Skip credits" while one is on screen, else null. */
    var skipLabel by mutableStateOf<String?>(null)
    /** #591: a d-pad press asked the Skip pill to take focus (a counter), and whether this pill already had its turn. */
    var skipGrab by mutableIntStateOf(0)
    var skipGrabbed = false
    /** Open menu: null, "quick" (the small menu) or "options" (the full page with tabs). */
    var menu by mutableStateOf<String?>(null)
    /** Tab of the options page: "video", "audio", "subtitles". */
    var menuTab by mutableStateOf("playback")
    /** Title of the option whose choices are open, or null for the list. */
    var menuRow by mutableStateOf<String?>(null)
    /** Row to focus in a menu: "" the first, a row's title, or null to leave focus where it is. */
    var menuFocus by mutableStateOf<String?>("")
    internal fun closeMenuSession() {
        menu=null
        menuRow=null
        menuFocus=""
        menuTab="playback"
    }
    /** Bumped whenever an option's value may have changed, so menus read them again. */
    var optionsTick by mutableIntStateOf(0)
    /** Playback stats (HUD): label and value lines; empty when off. */
    var stats by mutableStateOf<List<StatsRow>>(emptyList())
    /** The accent colour (Settings > Appearance), for the progress bar and the menus. */
    var accent by mutableStateOf(Color(0xFFFF7A2F))
    /** Settings > Player > Player interface (PlayerInterfaces), for the layouts sharing these controls. */
    var design by mutableStateOf(PlayerInterfaces.MODERN)
    /** #577: jump lengths from Settings › Player › Seeking. */
    var seekShort by mutableStateOf(10_000L)
    var seekLong by mutableStateOf(30_000L)
    /** Seek thumbnails from Plex or Jellyfin, when the server has them. */
    var trickplay by mutableStateOf<app.ember.tv.mediaserver.Trickplay?>(null)
    /** #420: pictures read from a streamed file, when no server made thumbnails. */
    var streamThumbs by mutableStateOf<StreamSeekThumbs?>(null)
    /** #611: Seekr's pictures for this video, when a key is set and Seekr has them; and the timing nudge. */
    var seekrTrack by mutableStateOf<tv.seekr.previews.android.SeekrTrack?>(null)
    var seekrOffsetSec by mutableIntStateOf(0)
    /** #546: live TV. The bar is the programme on now (from [liveStart]) and can't be moved. */
    var live by mutableStateOf(false)
    /** #562: the parents guide for what's playing, and whether it's on screen now. */
    var advisory by mutableStateOf<List<app.ember.tv.tracker.ParentsGuide.Entry>>(emptyList())
    var advisoryShown by mutableStateOf(false)
    var advisorySeries by mutableStateOf(false)
    var liveStart by mutableLongStateOf(0L)
}

/** #546: the left time: elapsed, or on live TV the clock. */
internal fun positionLabel(s: ControlsState, ms: Long): String = if (s.live) clock(s.liveStart + ms) else time(ms)

/** #546: the right time: the length, or on live TV when the programme ends ("LIVE" without a guide). */
internal fun endLabel(s: ControlsState, none: String = "—:—"): String = when {
    s.live -> if (s.duration > 0) clock(s.liveStart + s.duration) else "LIVE"
    s.duration > 0 -> time(s.duration)
    else -> none
}

private fun clock(at: Long): String = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))

/** #577: the jump buttons show their length where an icon for it exists. */
internal object SeekIcons {
    fun back(ms: Long) = when (ms) { 5_000L -> Icons.Outlined.Replay5; 10_000L -> Icons.Outlined.Replay10; 30_000L -> Icons.Outlined.Replay30; else -> Icons.Outlined.Replay }
    fun forward(ms: Long) = when (ms) { 5_000L -> Icons.Outlined.Forward5; 10_000L -> Icons.Outlined.Forward10; 30_000L -> Icons.Outlined.Forward30; else -> Icons.Outlined.FastForward }
}

/** What the buttons do; PlayerActivity provides them. */
class ControlsActions(
    val playPause: () -> Unit,
    val seekBy: (Long) -> Unit,
    val skip: () -> Unit,
    /** Opens a menu: "quick", or "options" on a tab ("video", "audio", "subtitles"). */
    val openMenu: (String, String?) -> Unit,
    /** The rows of a menu: "quick", "video", "audio" or "subtitles". */
    val options: (String) -> List<OptionRow>,
    val next: () -> Unit,
    val playEpisode: (Int) -> Unit,
    /** Any key on the controls: keeps them from hiding. */
    val touched: () -> Unit,
    val queue: () -> Unit = {},
    val close: () -> Unit = {},
    /** Quick choices outside the menus: an index into [ControlsState.audioTracks] / [ControlsState.subtitleOptions]. */
    val pickAudio: (Int) -> Unit = {},
    val pickSubtitle: (Int) -> Unit = {},
    /** #591: Left and Right from the Skip pill: the short jump, as with the controls hidden. */
    val jump: (Long) -> Unit = {},
    /** #580: "Wrong subtitles?": the next-best subtitle in the same language. */
    val nextSubtitle: () -> Unit = {},
    /** #546: live TV's guide. */
    val guide: () -> Unit = {},
    /** #553: live TV's channel up (+1) and down (-1). */
    val channel: (Int) -> Unit = {},
)

private val Scrim = Color(0xCC000000)
internal val Soft = Color(0xFFB9BDC4)
internal val PillFocus:Color
    @Composable get()=app.ember.tv.ui.PillColor

/** #650: menu rows as on Apple TV: dimmed text until focused, dark text on the focus pill. */
internal val RowInk = Color(0xFF1F1F1F)
internal val RowDim = Color.White.copy(alpha = .62f)
internal fun rowText(focused: Boolean) = if (focused) RowInk else RowDim
internal fun rowSoft(focused: Boolean) = if (focused) RowInk.copy(alpha = .6f) else Color.White.copy(alpha = .42f)
internal val RowCorner = 12

@Composable
fun AdvancedControls(s: ControlsState, a: ControlsActions) {
    androidx.compose.runtime.CompositionLocalProvider(LocalPlayerAccent provides s.accent) {
    Box(Modifier.fillMaxSize()) {
        StatsHud(s)
        ParentalAdvisory(s)
        // Hidden under a menu, which sits in the same corner.
        if (s.menu == null && s.sheet == null) SkipPill(s, a)
        // #529: Sound, Subtitles and Episodes open from the corner like the settings menu; the controls fade out under them.
        val corner = s.sheet in CORNER_SHEETS
        val motion = app.ember.tv.ui.PolishMotion.duration(app.ember.tv.ui.TvTokens.Motion.Panel,
            app.ember.tv.ui.LocalRenderOptions.current, app.ember.tv.ui.LocalReduceMotion.current)
        val controlsAlpha = androidx.compose.animation.core.animateFloatAsState(
            if (corner) 0f else 1f,
            animationSpec = androidx.compose.animation.core.tween(motion, easing = app.ember.tv.ui.PanelEaseOut),
            label = "controls",
        )
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = controlsAlpha.value }) {
            if(isEmberX)EmberXControls(s,a) else if(s.design==PlayerInterfaces.STREAMING)StreamingControls(s,a) else PlaybackOverlay(s,a)
        }
        if (corner) CornerSheet(s, a)
        when (s.menu) {
            "quick" -> QuickMenu(s, a)
            "options" -> OptionsPage(s, a)
        }
    }
    }
}

/** The accent colour inside the player's controls and menus. */
internal val LocalPlayerAccent = androidx.compose.runtime.staticCompositionLocalOf { Color(0xFFFF7A2F) }

/**
 * #608: when seek pictures are shown, steps on the progress bar move from picture to picture, so the
 * time shown and the place you land are the picture's own time.
 */
internal object SeekGrid {
    /** The spacing of the pictures in use, or 0 for none. */
    fun of(s: ControlsState): Long {
        s.trickplay?.takeIf { it.valid && it.intervalMs in 1_000L..60_000L }?.let { return it.intervalMs }
        if (s.streamThumbs != null && !app.ember.tv.player.nuvio.SeekThumbnails.offForUhdHdr) return StreamSeekThumbs.GRID_MS
        if (s.seekrTrack != null) return StreamSeekThumbs.GRID_MS
        return 0
    }

    /** From the picture nearest [baseMs], [deltaMs] rounded to whole pictures (at least one). */
    fun step(baseMs: Long, deltaMs: Long, grid: Long, durationMs: Long): Long {
        val center = (baseMs.coerceAtLeast(0) + grid / 2) / grid * grid
        val steps = kotlin.math.max(1L, kotlin.math.round(kotlin.math.abs(deltaMs).toDouble() / grid).toLong())
        return (center + (if (deltaMs >= 0) steps else -steps) * grid).coerceIn(0L, durationMs)
    }
}

/** #592: how long after the last Left or Right on the progress bar playback jumps to the chosen point. */
internal const val SEEK_SETTLE_MS = 700L

/** "Skip intro" pill, bottom right; shown with or without the controls. OK skips. */
@Composable
private fun SkipPill(s: ControlsState, a: ControlsActions) {
    val label = s.skipLabel ?: return
    var focused by remember { mutableStateOf(false) }
    // #591: the first d-pad press while it shows moves focus here.
    val fr = remember { FocusRequester() }
    val grabAtStart = remember { s.skipGrab }
    LaunchedEffect(s.skipGrab) { if (s.skipGrab != grabAtStart) runCatching { fr.requestFocus() } }
    val bottom = if (!s.visible)56.dp else if(s.design in listOf(PlayerInterfaces.MODERN,PlayerInterfaces.BASIC))s.overlayHeightDp.dp+30.dp else 190.dp
    Box(Modifier.fillMaxSize().padding(end = 56.dp, bottom = bottom), contentAlignment = Alignment.BottomEnd) {
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (focused) PillFocus else Color(0xCC1D1E22))
                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(50))
                .focusRequester(fr)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (ok && e.type == KeyEventType.KeyUp) a.skip()
                    // #591: from the pill, Left and Right seek; Up and Down go to the controls.
                    val side = e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                    val vertical = e.key == Key.DirectionUp || e.key == Key.DirectionDown
                    if (side && e.type == KeyEventType.KeyDown) a.jump(if (e.key == Key.DirectionRight) s.seekShort else -s.seekShort)
                    if (vertical && e.type == KeyEventType.KeyUp) { a.touched(); s.shownAt = android.os.SystemClock.elapsedRealtime() }
                    ok || side || vertical
                }
                .focusable()
                .padding(horizontal = 26.dp, vertical = 12.dp),
        ) {
            Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (focused) Color(0xFF1F1F1F) else Color.White)
        }
    }
}


internal fun time(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    val h = t / 3600
    val m = (t % 3600) / 60
    val sec = t % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

/** A round icon button: outlined, filled white with a dark icon when focused. */
@Suppress("ModifierParameter") // big is the common option; modifier is always passed by name.
@Composable
private fun IconButton(icon: ImageVector, label: String, big: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val size = if(big && isEmberX)56.dp else if (big) 48.dp else 40.dp
    Focusable(onClick=onClick,modifier=modifier.size(size).onFocusChanged {focused=it.isFocused},
        radius=TvTokens.Shape.Pill,container=Wash,focusedContainer=PillColor,focusedContent=OnPillColor,outline=false,focusedScale=TvTokens.Focus.Round) {
        // Focused: the white focus fill shows as designed; the glass returns when focus leaves (#39).
        Box(Modifier.fillMaxSize().navigationGlass(CircleShape,focused=focused),contentAlignment=Alignment.Center) {
            Image(icon,contentDescription=label,colorFilter=ColorFilter.tint(if(focused)OnPillColor else Color.White),modifier=Modifier.size(if(big)26.dp else 21.dp))
        }
    }
}

/** The progress bar. Focused, Left and Right move a preview point; OK jumps there. */
@Composable
internal fun SeekBar(s: ControlsState, a: ControlsActions, modifier:Modifier=Modifier, cinematic:Boolean=false, down: FocusRequester? = null, thin:Boolean=false, plain:Boolean=false) {
    var focused by remember { mutableStateOf(false) }
    // #592: Left and Right seek: the point moves at once and playback jumps there a moment after the last press
    // (OK jumps straight away), so quick presses add up and the seek pictures can follow.
    var moves by remember { mutableIntStateOf(0) }
    LaunchedEffect(moves) {
        if (moves == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(SEEK_SETTLE_MS)
        if (s.seekPreview >= 0f) { a.seekBy((s.seekPreview * s.duration.coerceAtLeast(1)).toLong() - s.position); s.seekPreview = -1f }
    }
    val dur = s.duration.coerceAtLeast(1)
    val played = if (s.seekPreview >= 0f) s.seekPreview else s.position.toFloat() / dur
    Box(
        modifier.fillMaxWidth().height(if(cinematic)24.dp else 18.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) s.seekPreview = -1f
            }
            .onKeyEvent { e ->
                if(cinematic && s.duration<=0)return@onKeyEvent false
                // #546: live TV can't be moved through.
                if (s.live) return@onKeyEvent false
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (e.type != KeyEventType.KeyDown) {
                    if (e.type == KeyEventType.KeyUp && ok && !e.nativeKeyEvent.isCanceled) {
                        // #595: OK jumps to the chosen point, or pauses and plays when none is chosen.
                        if (s.seekPreview >= 0f) { a.seekBy((s.seekPreview * dur).toLong() - s.position); s.seekPreview = -1f }
                        else a.playPause()
                        return@onKeyEvent true
                    }
                    return@onKeyEvent false
                }
                if (ok) return@onKeyEvent true
                val step = when {
                    e.nativeKeyEvent.repeatCount > 20 -> maxOf(120_000L, s.seekLong)
                    e.nativeKeyEvent.repeatCount > 6 -> s.seekLong
                    else -> s.seekShort
                }
                when (e.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        val base = if (s.seekPreview >= 0f) s.seekPreview * dur else s.position.toFloat()
                        val delta = if (e.key == Key.DirectionRight) step else -step
                        // #608: with seek pictures, each press moves a whole picture and lands on its time.
                        val grid = SeekGrid.of(s)
                        s.seekPreview = if (grid > 0) SeekGrid.step(base.toLong(), delta, grid, dur).toFloat() / dur
                            else ((base + delta) / dur).coerceIn(0f, 1f)
                        moves++
                        true
                    }
                    else -> false
                }
            }
            // #605: Down from the bar goes to Play.
            .then(if (down != null) Modifier.focusProperties { this.down = down } else Modifier)
            .focusable(enabled=!cinematic || s.duration>0),
        contentAlignment = Alignment.CenterStart,
    ) {
        if(cinematic) {
            CinematicTimeline(played,(s.buffered.toFloat()/dur).coerceIn(0f,1f),focused,s.accent,now=(s.position.toFloat()/dur).coerceIn(0f,1f),plain=plain)
            return@Box
        }
        if(thin) {
            // #651: Apple TV style: a thin white line; while seeking the span to the point is lighter and a tick marks it.
            val now=(s.position.toFloat()/dur).coerceIn(0f,1f)
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                val line=(if(focused)5 else 4).dp.toPx()
                val y=size.height/2
                fun x(f:Float)=size.width*f.coerceIn(0f,1f)
                val cap=androidx.compose.ui.graphics.StrokeCap.Round
                drawLine(Color.White.copy(alpha=.26f),androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(size.width,y),line,cap)
                drawLine(Color.White.copy(alpha=.36f),androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(x((s.buffered.toFloat()/dur)),y),line,cap)
                drawLine(Color.White,androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(x(minOf(now,played)),y),line,cap)
                if(s.seekPreview>=0f) {
                    drawLine(Color.White.copy(alpha=.6f),androidx.compose.ui.geometry.Offset(x(minOf(now,played)),y),androidx.compose.ui.geometry.Offset(x(maxOf(now,played)),y),line,cap)
                    drawLine(Color.White,androidx.compose.ui.geometry.Offset(x(played),0f),androidx.compose.ui.geometry.Offset(x(played),size.height),2.dp.toPx(),cap)
                } else if(focused) drawCircle(Color.White,line*1.3f,androidx.compose.ui.geometry.Offset(x(played),y))
            }
            return@Box
        }
        val h = if (focused) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF)))
        Box(Modifier.fillMaxWidth((s.buffered.toFloat() / dur).coerceIn(0f, 1f)).height(h).clip(RoundedCornerShape(50)).background(Color(0x66FFFFFF)))
        Box(Modifier.fillMaxWidth(played.coerceIn(0f, 1f)).height(h).clip(RoundedCornerShape(50)).background(s.accent))
        if (focused) {
            Row(Modifier.fillMaxWidth(played.coerceIn(0.001f, 1f)), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(16.dp).clip(CircleShape).background(s.accent).border(2.dp, Color.White, CircleShape))
            }
        }
    }
}

/** Synopsis on the left, cast and crew on the right (with photos), as on the reference player. */
@Composable
internal fun InfoPanel(d: PlayerDetails) {
    Row(Modifier.fillMaxSize().padding(start = 56.dp, end = 56.dp, top = 120.dp, bottom = 190.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Column(Modifier.weight(1f)) {
            if (!d.synopsis.isNullOrBlank()) {
                Text(stringResource(R.string.ui_synopsis), fontSize = 13.sp, color = Soft, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Text(d.synopsis, fontSize = 17.sp, lineHeight = 25.sp, color = Color.White, maxLines = 7, overflow = TextOverflow.Ellipsis)
            }
        }
        if (d.cast.isNotEmpty()) {
            Column(Modifier.width(260.dp).fillMaxHeight()) {
                Text(stringResource(R.string.ui_cast_crew_2), fontSize = 13.sp, color = Soft, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(d.cast) { p ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF3A3B40)), contentAlignment = Alignment.Center) {
                                Text(p.name.take(1), fontSize = 16.sp, color = Color.White)
                                if (!p.photo.isNullOrBlank()) AsyncImage(model = p.photo, contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Column {
                                Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                                p.role?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A panel on the right for choosing a sound track or an episode. */
@Composable
internal fun SideSheet(title: String, start: Int = 0, wide: Boolean = false, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.padding(18.dp).width(if (wide) 290.dp else 300.dp).fillMaxHeight(if (wide) .80f else .72f).clip(RoundedCornerShape(24.dp))
                .background(Color(0xF21D1E22)).padding(vertical = 10.dp),
        ) {
            if (wide) {
                Text(title, fontSize = 13.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .7f), modifier = Modifier.padding(start = 24.dp, top = 6.dp, bottom = 10.dp))
                Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = .12f)))
                Spacer(Modifier.height(10.dp))
            } else {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 24.dp, bottom = 10.dp))
            }
            // Opens scrolled near [start], so the row that takes focus is already on screen.
            LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState((start - 3).coerceAtLeast(0)), content = content)
        }
    }
}

@Composable
internal fun SheetRow(label: String, first: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (first) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Box(
        Modifier.focusRequester(fr).fillMaxWidth().padding(horizontal = 10.dp).clip(RoundedCornerShape(RowCorner.dp))
            .background(if (focused) PillFocus else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (ok && e.type == KeyEventType.KeyUp) onClick()
                ok
            }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(label, fontSize = 13.sp, color = rowText(focused), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * #420: the seek preview above the progress bar, following the preview point: three pictures
 * (10 seconds before, the target, 10 seconds after) with their times, the target larger. Pictures
 * come from the media server's thumbnails, a local file, or the streamed file itself.
 */
@Composable
internal fun SeekStripPlaced(s: ControlsState, modifier: Modifier = Modifier, single: Boolean = false) {
    // #609: the strip stays a moment after you stop or land, so it doesn't flash between presses.
    val last = remember { floatArrayOf(-1f) }
    var linger by remember { mutableStateOf(false) }
    val scrubbing = s.seekPreview >= 0f
    LaunchedEffect(scrubbing) { if (scrubbing) linger = true else { kotlinx.coroutines.delay(SEEK_STRIP_LINGER_MS); linger = false } }
    if (scrubbing) last[0] = s.seekPreview
    val fraction = if (scrubbing) s.seekPreview else if (linger && last[0] >= 0f) last[0] else return
    if (s.duration <= 0) return
    val trick = s.trickplay?.takeIf { it.valid }
    val stream = s.streamThumbs
    val seekr = s.seekrTrack
    if (trick == null && stream == null && s.localUri == null && seekr == null) return
    // #479: pictures are asked for here, and the strip waits for the first real one: no black boxes.
    if (trick == null && stream != null) {
        val at = (fraction * s.duration).toLong()
        val times = StreamSeekThumbs.strip(at, s.duration)
        val center = StreamSeekThumbs.snap(at).coerceAtMost(s.duration)
        LaunchedEffect(times) {
            kotlinx.coroutines.delay(150)
            stream.request(listOf(center) + times.filter { it != center })
        }
        // Read so the strip redraws as pictures arrive.
        app.ember.tv.player.nuvio.SeekThumbnails.tick.intValue
        // #572: say why there are none when it's the 4K/HDR setting (unless Seekr has pictures).
        if (app.ember.tv.player.nuvio.SeekThumbnails.offForUhdHdr && seekr == null) {
            Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Seek pictures are off for 4K and HDR. Turn them on in Settings › Player.", fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xCC202226)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
            return
        }
        if (s.localUri == null && seekr == null && times.all { stream.thumbFor(it) == null }) return
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (single) SINGLE_WIDTH else if (s.localUri != null && trick == null) 240.dp else STRIP_WIDTH
        val x = (maxWidth * fraction - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
        Box(Modifier.offset(x = x)) { if (single) SeekPicture(s, trick, stream, fraction) else SeekStrip(s, trick, stream, fraction) }
    }
}

private const val SEEK_STRIP_LINGER_MS = 1_500L

private val STRIP_WIDTH = 584.dp

private val SINGLE_WIDTH = 360.dp

/** #651: one large picture for the point, its time under it and how far it is from where you are. */
@Composable
private fun SeekPicture(s: ControlsState, trick: app.ember.tv.mediaserver.Trickplay?, stream: StreamSeekThumbs?, fraction: Float) {
    val at = (fraction * s.duration).toLong()
    val center = StreamSeekThumbs.snap(at).coerceAtMost(s.duration)
    app.ember.tv.player.nuvio.SeekThumbnails.tick.intValue
    Column(Modifier.width(SINGLE_WIDTH), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(SINGLE_WIDTH, SINGLE_WIDTH * 9f / 16f).clip(RoundedCornerShape(12.dp)).background(Color.Black)
            .border(2.dp, Color.White, RoundedCornerShape(12.dp))) {
            when {
                trick != null -> TrickCell(trick, at, SINGLE_WIDTH)
                stream == null && s.seekrTrack == null -> s.localUri?.let { LocalSeekPreview(it, at) }
                else -> {
                    val own = stream?.exactFor(center)
                    val fromSeekr = s.seekrTrack?.let { track -> seekrPicture(track, center, s.seekrOffsetSec) }
                    (own ?: fromSeekr ?: stream?.thumbFor(center))?.let { frame ->
                        androidx.compose.foundation.Image(frame.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        val delta = at - s.position
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(time(at), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text((if (delta >= 0) "+" else "-") + time(kotlin.math.abs(delta)), fontSize = 13.sp, color = RowDim)
        }
    }
}

@Composable
private fun SeekStrip(s: ControlsState, trick: app.ember.tv.mediaserver.Trickplay?, stream: StreamSeekThumbs?, fraction: Float) {
    val at = (fraction * s.duration).toLong()
    if (trick == null && stream == null && s.seekrTrack == null) { s.localUri?.let { LocalSeekPreview(it, at) }; return }
    val times = StreamSeekThumbs.strip(at, s.duration)
    val center = StreamSeekThumbs.snap(at).coerceAtMost(s.duration)
    // #626: read here too, so the strip itself redraws when a picture arrives from storage (the parent's
    // read alone let Compose skip this part, leaving every spot on the same stand-in picture).
    app.ember.tv.player.nuvio.SeekThumbnails.tick.intValue
    Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x99202226)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        times.forEach { t ->
            val big = t == center
            val w = if (big) 232.dp else 156.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(w, w * 9f / 16f).clip(RoundedCornerShape(10.dp)).background(Color.Black)
                    .then(if (big) Modifier.border(2.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier)) {
                    if (trick != null) TrickCell(trick, if (big) at else t, w)
                    else {
                        // #611: Ember's own picture for this exact spot, else Seekr's, else Ember's nearest.
                        val own = stream?.exactFor(t)
                        val fromSeekr = s.seekrTrack?.let { track -> seekrPicture(track, t, s.seekrOffsetSec) }
                        (own ?: fromSeekr ?: stream?.thumbFor(t))?.let { frame ->
                            androidx.compose.foundation.Image(frame.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                Text(time(if (big) at else t), fontSize = if (big) 14.sp else 12.sp, color = if (big) Color.White else Soft,
                    fontWeight = if (big) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/** #611: Seekr's picture for [atMs], loaded off the main thread; null until it's ready. */
@Composable
private fun seekrPicture(track: tv.seekr.previews.android.SeekrTrack, atMs: Long, offsetSec: Int): android.graphics.Bitmap? {
    val picture by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, track, atMs, offsetSec) {
        value = runCatching { track.offsetMs = offsetSec * 1000L; track.thumbnailFor(atMs)?.bitmap }.getOrNull()
    }
    return picture
}

/** One cell of a server's thumbnail sheet, scaled to [w]. */
@Composable
private fun TrickCell(t: app.ember.tv.mediaserver.Trickplay, positionMs: Long, w: androidx.compose.ui.unit.Dp) {
    val (url, col, row) = t.at(positionMs)
    val h = w * (t.height.toFloat() / t.width.coerceAtLeast(1))
    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.FillBounds,
        modifier = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset(x = -w * col, y = -h * row).requiredSize(w * t.cols, h * t.rows))
}

/** One seek thumbnail: the right cell of a Plex/Jellyfin sprite sheet, cropped. */
@Composable
internal fun Thumbnail(t: app.ember.tv.mediaserver.Trickplay, positionMs: Long) {
    if (!t.valid) return
    val (url, col, row) = t.at(positionMs)
    val w = 240.dp
    val h = w * (t.height.toFloat() / t.width.coerceAtLeast(1))
    Box(Modifier.size(w, h).clip(RoundedCornerShape(10.dp)).background(Color.Black).border(2.dp, Color.White, RoundedCornerShape(10.dp))) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset(x = -w * col, y = -h * row)
                .requiredSize(w * t.cols, h * t.rows),
        )
    }
}


/**
 * #651: the Basic look, laid out as on Apple TV: the title at the bottom left, round buttons for
 * subtitles, sound and settings on the right above a thin bar, the time under the bar, and text tabs
 * (Info, Episodes, Next episode) below. While seeking, one large picture follows the point.
 */
@Composable
private fun EmberXControls(s:ControlsState,a:ControlsActions) {
    AnimatedVisibility(s.visible,enter=fadeIn(),exit=fadeOut()) {
        val play=remember {FocusRequester()}
        val bar=remember {FocusRequester()}
        val firstTab=remember {FocusRequester()}
        val seekable=!s.live && s.duration>0
        // #592: the progress bar first, so Left and Right seek; the play button when it can't seek.
        LaunchedEffect(s.shownAt){runCatching {if(seekable)bar.requestFocus() else play.requestFocus()}}
        val scrubbing=s.seekPreview>=0f
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent,.42f to Color.Transparent,1f to Color.Black.copy(alpha=.9f)))
            .onKeyEvent {a.touched();false}) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start=56.dp,end=56.dp,bottom=24.dp)) {
                // The title and the round buttons step aside while seeking, so the picture has the room.
                Row(Modifier.fillMaxWidth().graphicsLayer {alpha=if(scrubbing)0f else 1f},verticalAlignment=Alignment.Bottom,
                    horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        val show=s.details?.name ?: s.title
                        val episodeTitle=s.details?.episodeTitle?.takeIf {it.isNotBlank()}
                        val over=if(episodeTitle!=null)listOfNotNull(show,s.seasonEpisode).filter(String::isNotBlank).joinToString(" · ") else s.seasonEpisode
                        over?.takeIf {it.isNotBlank()}?.let {Text(it,fontSize=15.sp,color=RowDim,maxLines=1,overflow=TextOverflow.Ellipsis)}
                        Text(episodeTitle ?: show,fontSize=32.sp,lineHeight=36.sp,fontWeight=FontWeight.SemiBold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    RoundButtons(s,a)
                }
                Spacer(Modifier.height(14.dp))
                // The picture sits over the bar without moving it.
                Box(Modifier.fillMaxWidth().height(0.dp)) {
                    SeekStripPlaced(s,Modifier.wrapContentHeight(Alignment.Bottom,unbounded=true).padding(bottom=6.dp),single=true)
                }
                SeekBar(s,a,Modifier.focusRequester(bar),down=firstTab,thin=true)
                Row(Modifier.fillMaxWidth().padding(top=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    val at=if(scrubbing)(s.seekPreview*s.duration).toLong() else s.position
                    PlayGlyph(s,a,Modifier.focusRequester(play),focusable=!seekable)
                    Text(positionLabel(s,at),fontSize=14.sp,color=RowDim)
                    Spacer(Modifier.weight(1f))
                    Text(if(seekable)"-"+time((s.duration-at).coerceAtLeast(0)) else endLabel(s),fontSize=14.sp,color=RowDim)
                }
                Row(Modifier.padding(top=10.dp).graphicsLayer {alpha=if(scrubbing)0f else 1f},horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    var first=true
                    @Composable fun tab(label:String,onClick:()->Unit) {
                        TextTab(label,if(first)Modifier.focusRequester(firstTab) else Modifier,onClick);first=false
                    }
                    if(!s.live && s.details!=null)tab("Info") {s.sheet=if(s.sheet=="info")null else "info"}
                    if(s.nextEpisodes.isNotEmpty())tab("Episodes") {s.sheet=if(s.sheet=="episodes")null else "episodes"}
                    if(s.nextEpisodes.isNotEmpty() || s.fileQueueNext)tab(if(s.fileQueueLabel!=null)"Next file" else "Next episode",a.next)
                    if(s.fileQueueLabel!=null)tab("Queue",a.queue)
                    if(s.live) {
                        tab("Guide",a.guide)
                        tab("Previous channel") {a.channel(-1)}
                        tab("Next channel") {a.channel(1)}
                    }
                }
            }
            if(s.sheet=="info")s.details?.let {InfoPanel(it)}
        }
    }
}

/** #651: play or pause as a glyph beside the time; a button only when the bar can't take OK (live TV). */
@Composable
private fun PlayGlyph(s:ControlsState,a:ControlsActions,modifier:Modifier,focusable:Boolean) {
    var focused by remember {mutableStateOf(false)}
    val icon=if(s.playing)Icons.Outlined.Pause else Icons.Outlined.PlayArrow
    val label=if(s.playing)"Pause" else "Play"
    if(!focusable) {
        Image(icon,label,colorFilter=ColorFilter.tint(RowDim),modifier=Modifier.size(18.dp))
        return
    }
    Box(modifier.size(32.dp).clip(CircleShape).background(if(focused)PillFocus else Color.Transparent)
        .onFocusChanged {focused=it.isFocused}
        .onKeyEvent {e->
            val ok=e.key==Key.DirectionCenter || e.key==Key.Enter || e.key==Key.NumPadEnter
            if(ok && e.type==KeyEventType.KeyUp)a.playPause()
            ok
        }
        .semantics {contentDescription=label;onClick {a.playPause();true}}
        .focusable(),contentAlignment=Alignment.Center) {
        Image(icon,null,colorFilter=ColorFilter.tint(rowText(focused)),modifier=Modifier.size(18.dp))
    }
}

/** #651: Subtitles, Sound and Settings as round buttons; focus comes back to the one that opened a list. */
@Composable
private fun RoundButtons(s:ControlsState,a:ControlsActions) {
    val subtitles=remember {FocusRequester()}
    val sound=remember {FocusRequester()}
    var last by remember {mutableStateOf<String?>(null)}
    LaunchedEffect(s.sheet) {
        val closed=last
        last=s.sheet
        if(s.sheet==null && s.menu==null)runCatching {when(closed){SUBTITLE_SHEET->subtitles.requestFocus();SOUND_SHEET->sound.requestFocus()}}
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        if(s.subtitleOptions.isNotEmpty())RoundButton(Icons.Outlined.Subtitles,"Subtitles",Modifier.focusRequester(subtitles)) {s.sheet=if(s.sheet==SUBTITLE_SHEET)null else SUBTITLE_SHEET}
        if(s.audioTracks.isNotEmpty())RoundButton(Icons.AutoMirrored.Outlined.VolumeUp,"Sound",Modifier.focusRequester(sound)) {s.sheet=if(s.sheet==SOUND_SHEET)null else SOUND_SHEET}
        RoundButton(Icons.Outlined.Settings,"Player settings") {a.openMenu("quick",null)}
    }
}

@Composable
private fun RoundButton(icon:ImageVector,label:String,modifier:Modifier=Modifier,onClick:()->Unit) {
    var focused by remember {mutableStateOf(false)}
    Box(modifier.size(44.dp).clip(CircleShape).background(if(focused)PillFocus else Color.White.copy(alpha=.08f))
        .onFocusChanged {focused=it.isFocused}
        .onKeyEvent {e->
            val ok=e.key==Key.DirectionCenter || e.key==Key.Enter || e.key==Key.NumPadEnter
            if(ok && e.type==KeyEventType.KeyUp)onClick()
            ok
        }
        .semantics {contentDescription=label;onClick {onClick();true}}
        .focusable(),contentAlignment=Alignment.Center) {
        Image(icon,null,colorFilter=ColorFilter.tint(if(focused)RowInk else Color.White.copy(alpha=.8f)),modifier=Modifier.size(22.dp))
    }
}

/** #651: a text tab under the bar: dimmed until focused, then the white pill. */
@Composable
private fun TextTab(label:String,modifier:Modifier=Modifier,onClick:()->Unit) {
    var focused by remember {mutableStateOf(false)}
    Box(modifier.clip(RoundedCornerShape(RowCorner.dp)).background(if(focused)PillFocus else Color.Transparent)
        .onFocusChanged {focused=it.isFocused}
        .onKeyEvent {e->
            val ok=e.key==Key.DirectionCenter || e.key==Key.Enter || e.key==Key.NumPadEnter
            if(ok && e.type==KeyEventType.KeyUp)onClick()
            ok
        }
        .semantics {role=androidx.compose.ui.semantics.Role.Button;onClick {onClick();true}}
        .focusable().padding(horizontal=12.dp,vertical=6.dp)) {
        Text(label,fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=rowText(focused),maxLines=1)
    }
}

internal const val SOUND_SHEET = "sound"
internal const val SUBTITLE_SHEET = "subtitles"

/**
 * Subtitles and Sound open a short list on the right instead of the full Options page: the current
 * choice is ticked and focused, picking applies it and closes the list, and Back closes it. Focus
 * returns to the button that opened it. The last line opens the full settings for that tab.
 */
@Composable
private fun TrackButtons(s: ControlsState) {
    val subtitles = remember { FocusRequester() }
    val sound = remember { FocusRequester() }
    var last by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.sheet) {
        val closed = last
        last = s.sheet
        if (s.sheet == null && s.menu == null) runCatching { when (closed) { SUBTITLE_SHEET -> subtitles.requestFocus(); SOUND_SHEET -> sound.requestFocus() } }
    }
    IconButton(Icons.Outlined.Subtitles, "Subtitles", modifier = Modifier.focusRequester(subtitles)) { s.sheet = if (s.sheet == SUBTITLE_SHEET) null else SUBTITLE_SHEET }
    IconButton(Icons.AutoMirrored.Outlined.VolumeUp, "Sound", modifier = Modifier.focusRequester(sound)) { s.sheet = if (s.sheet == SOUND_SHEET) null else SOUND_SHEET }
}

