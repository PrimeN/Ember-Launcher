package app.ember.tv.player

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.ui.*
import java.util.Date

private val Ivory=Color(0xFFF8F3ED)
private val Coal=Color(0xFF101012)
private val ControlIds=listOf("back","rewind","play","forward","next","audio","subtitles","episodes","guide","chdown","chup","queue","settings","info")

/** Saved Basic/Modern choices share transport behavior; only their presentation differs. */
@Composable
internal fun PlaybackOverlay(s:ControlsState,a:ControlsActions) {
    val glass=s.design!=PlayerInterfaces.BASIC
    val render=LocalRenderOptions.current
    val motion=render.animationMillis(TvTokens.Motion.Panel,LocalReduceMotion.current)
    AnimatedVisibility(s.visible,enter=fadeIn(tween(motion)),exit=fadeOut(tween(motion))) {
        val requesters=remember {ControlIds.associateWith {FocusRequester()}}
        val timeline=remember {FocusRequester()}
        val modal=s.sheet!=null || s.menu!=null
        LaunchedEffect(s.shownAt,s.sheet,s.menu) {
            if(!modal) {
                val target=s.returnControl ?: "play"
                withFrameNanos {}
                // #592: a fresh show starts on the timeline, so Left and Right seek.
                val onTimeline=s.returnControl==null && !s.live && s.duration>0 && runCatching {timeline.requestFocus()}.getOrNull()==true
                val restored=onTimeline || runCatching {requesters[target]?.requestFocus()}.getOrNull()==true
                val fallback=if(restored)false else runCatching {requesters.getValue("play").requestFocus()}.getOrDefault(false)
                if(restored || fallback)s.returnControl=null
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().testTag(if(glass)"player_glass" else "player_cinema")
            .onPreviewKeyEvent {a.touched();false}) {
            val density=LocalDensity.current
            val narrow=maxWidth<600.dp || density.fontScale>1.3f
            val inset=if(maxWidth<680.dp)20.dp else 32.dp
            val button=if(maxHeight<420.dp)36.dp else 40.dp
            var dockHeight by remember {mutableStateOf(140.dp)}
            fun rememberOrigin(id:String) {s.returnControl=id}
            @Composable fun control(id:String,icon:ImageVector,label:String,enabled:Boolean=true,large:Boolean=false,action:()->Unit) {
                PlaybackControl(icon,label,glass,modifier=Modifier.focusRequester(requesters.getValue(id))
                    .focusProperties {canFocus=!modal}.testTag("player_$id"),enabled=enabled,
                    size=if(large)button+4.dp else button,onClick=action)
            }
            if(!glass)Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.34f)
                .background(Brush.verticalGradient(listOf(Color.Transparent,Coal.copy(alpha=.84f)))))
            Row(Modifier.fillMaxWidth().padding(horizontal=inset,vertical=20.dp),verticalAlignment=Alignment.CenterVertically) {
                control("back",Icons.AutoMirrored.Outlined.ArrowBack,stringResource(R.string.player_back),action=a.close)
                Spacer(Modifier.weight(1f))
                EmberLogo(22.dp,Ivory)
            }
            val dock=Modifier.align(Alignment.BottomCenter).padding(start=inset,end=inset,bottom=20.dp)
                .fillMaxWidth().onSizeChanged {dockHeight=with(density){it.height.toDp()};s.overlayHeightDp=dockHeight.value}
            val material=if(glass)Modifier.clip(RoundedCornerShape(TvTokens.Shape.NativePill.dp))
                .background(Brush.verticalGradient(listOf(Color(0xA3292B2E),Color(0xBF15181C))))
                .border(.7.dp,Color.White.copy(alpha=.14f),RoundedCornerShape(TvTokens.Shape.NativePill.dp)) else Modifier
            Column(dock.then(material).padding(horizontal=if(glass)18.dp else 0.dp,vertical=if(glass)12.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        Text(s.details?.name ?: s.title,color=Ivory,fontSize=18.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        val episode=listOfNotNull(s.seasonEpisode,s.details?.episodeTitle).filter(String::isNotBlank).joinToString(" · ")
                        if(episode.isNotEmpty())Text(episode,color=Soft,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    if(s.buffering)Text(stringResource(R.string.pl_buffering),color=Ivory,fontSize=12.sp)
                    else if(!narrow)PlaybackEndTime(s)
                }
                val positionLabel=stringResource(R.string.player_position)
                SeekBar(s,a,cinematic=true,plain=!glass,down=requesters.getValue("play"),modifier=Modifier.testTag("player_timeline").focusRequester(timeline).focusProperties {canFocus=!modal && s.duration>0}
                    .semantics {
                        contentDescription=positionLabel
                        if(s.duration>0) {
                            progressBarRangeInfo=ProgressBarRangeInfo((s.position.toFloat()/s.duration).coerceIn(0f,1f),0f..1f)
                            setProgress {fraction->
                                if(!fraction.isFinite())false else {a.seekBy((fraction.coerceIn(0f,1f)*s.duration).toLong()-s.position);true}
                            }
                        }
                    })
                Row(Modifier.fillMaxWidth()) {
                    Text(positionLabel(s,if(s.seekPreview>=0f)(s.seekPreview*s.duration).toLong() else s.position),color=Soft,fontSize=12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(endLabel(s),color=Soft,fontSize=12.sp)
                }
                @Composable fun transport() {
                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(!s.live)control("rewind",SeekIcons.back(s.seekShort),if(s.seekShort==10_000L)stringResource(R.string.player_back_ten) else "Back ${s.seekShort/1000} seconds",enabled=s.duration>0){a.seekBy(-s.seekShort)}
                        else control("chdown",Icons.Outlined.KeyboardArrowDown,"Channel down"){a.channel(-1)}
                        control("play",if(s.playing)Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            stringResource(if(s.playing)R.string.player_pause else R.string.player_play),large=true,action=a.playPause)
                        if(!s.live)control("forward",SeekIcons.forward(s.seekLong),if(s.seekLong==30_000L)stringResource(R.string.player_forward_thirty) else "Forward ${s.seekLong/1000} seconds",enabled=s.duration>0){a.seekBy(s.seekLong)}
                        else control("chup",Icons.Outlined.KeyboardArrowUp,"Channel up"){a.channel(1)}
                        if(s.nextEpisodes.isNotEmpty() || s.fileQueueNext)control("next",Icons.Outlined.SkipNext,
                            stringResource(if(s.fileQueueLabel!=null)R.string.player_next_file else R.string.ui_next_episode),action=a.next)
                    }
                }
                @Composable fun utilities() {
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if(s.audioTracks.isNotEmpty())control("audio",Icons.AutoMirrored.Outlined.VolumeUp,stringResource(R.string.player_audio)) {
                            rememberOrigin("audio");s.sheet=SOUND_SHEET
                        }
                        if(s.subtitleOptions.isNotEmpty())control("subtitles",Icons.Outlined.Subtitles,stringResource(R.string.settings_subtitles)) {
                            rememberOrigin("subtitles");s.sheet=SUBTITLE_SHEET
                        }
                        if(s.fileQueueLabel!=null)control("queue",Icons.AutoMirrored.Outlined.FormatListBulleted,stringResource(R.string.player_queue),action=a.queue)
                        else if(s.live)control("guide",Icons.Outlined.LiveTv,"Guide") { rememberOrigin("guide");a.guide() }
                        else if(s.nextEpisodes.isNotEmpty())control("episodes",Icons.AutoMirrored.Outlined.FormatListBulleted,stringResource(R.string.player_episodes)) {
                            rememberOrigin("episodes");s.sheet="episodes"
                        }
                        control("settings",Icons.Outlined.Settings,stringResource(R.string.player_settings)) {
                            rememberOrigin("settings");a.openMenu("quick",null)
                        }
                    }
                }
                if(narrow) {
                    Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.Center) {transport()}
                    Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        if(s.details!=null)control("info",Icons.Outlined.Info,stringResource(R.string.player_details)){rememberOrigin("info");s.sheet="info"}
                        else Spacer(Modifier.width(button))
                        utilities()
                    }
                } else Box(Modifier.fillMaxWidth().padding(top=6.dp)) {
                    // #652: on Ember, the buttons step aside for a short hint while seeking.
                    val hint=!glass && s.seekPreview>=0f
                    if(hint)Text("Left and right to move · OK to jump",color=Soft,fontSize=12.sp,modifier=Modifier.align(Alignment.Center))
                    if(s.details!=null)Box(Modifier.align(Alignment.CenterStart).graphicsLayer {alpha=if(hint)0f else 1f}) {
                        control("info",Icons.Outlined.Info,stringResource(R.string.player_details)){rememberOrigin("info");s.sheet="info"}
                    }
                    Box(Modifier.align(Alignment.Center).graphicsLayer {alpha=if(hint)0f else 1f}) {transport()}
                    Box(Modifier.align(Alignment.CenterEnd).graphicsLayer {alpha=if(hint)0f else 1f}) {utilities()}
                }
            }
            // #652: Ember shows one large picture for the point, as the Basic look does.
            SeekStripPlaced(s,Modifier.align(Alignment.BottomCenter).padding(start=inset,end=inset,bottom=dockHeight+30.dp),single=!glass)
            when(s.sheet) {
                "info"->s.details?.let {details->
                    Box(Modifier.fillMaxSize().focusProperties {onExit={cancelFocusChange()}}.focusGroup().background(Coal.copy(alpha=.92f))) {
                        InfoPanel(details)
                        val close=remember {FocusRequester()}
                        LaunchedEffect(Unit){close.requestFocus()}
                        PlaybackControl(Icons.AutoMirrored.Outlined.ArrowBack,stringResource(R.string.player_back),glass,
                            Modifier.padding(inset).focusRequester(close)) {s.sheet=null}
                    }
                }
            }
        }
    }
}

/** One surface owns the focus geometry. Cinema leaves unfocused icons unboxed. */
@Composable
private fun PlaybackControl(icon:ImageVector,label:String,glass:Boolean,modifier:Modifier=Modifier,enabled:Boolean=true,size:Dp=40.dp,onClick:()->Unit) {
    var focused by remember {mutableStateOf(false)}
    Focusable(onClick,modifier.size(size).onFocusChanged {focused=it.isFocused},radius=TvTokens.Shape.Pill,
        container=if(glass)Color.White.copy(alpha=.07f) else Color.Transparent,
        focusedContainer=Ivory,focusedContent=Coal,outline=false,focusedScale=TvTokens.Focus.None,enabled=enabled) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            // #652: Ember dims its icons until focused.
            Image(icon,label,Modifier.size(22.dp),colorFilter=ColorFilter.tint(when { !enabled->Ivory.copy(alpha=.32f);focused->Coal;glass->Ivory;else->Ivory.copy(alpha=.75f) }))
        }
    }
}

@Composable
internal fun CinematicTimeline(played:Float,buffered:Float,focused:Boolean,accent:Color,now:Float=played,plain:Boolean=false) {
    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
        val line=if(focused)4.dp.toPx() else 2.5.dp.toPx()
        val radius=if(focused)6.dp.toPx() else 4.dp.toPx()
        val start=Offset(radius,center.y);val width=(size.width-2*radius).coerceAtLeast(0f)
        drawLine(Color.White.copy(alpha=.21f),start,Offset(start.x+width,center.y),line,StrokeCap.Round)
        drawLine(Color.White.copy(alpha=.23f),start,Offset(start.x+width*buffered.coerceIn(0f,1f),center.y),line,StrokeCap.Round)
        val end=Offset(start.x+width*played.coerceIn(0f,1f),center.y)
        if(plain) {
            // #652: Ember: white up to now, lighter from now to the seek point.
            val nowAt=Offset(start.x+width*minOf(now,played).coerceIn(0f,1f),center.y)
            drawLine(Ivory,start,nowAt,line,StrokeCap.Round)
            if(played>now)drawLine(Ivory.copy(alpha=.55f),nowAt,end,line,StrokeCap.Round)
            else if(played<now)drawLine(Ivory.copy(alpha=.55f),end,Offset(start.x+width*now.coerceIn(0f,1f),center.y),line,StrokeCap.Round)
        } else drawLine(Brush.horizontalGradient(listOf(accent,lerp(accent,Ivory,.3f))),start,end,line,StrokeCap.Round)
        drawCircle(Ivory,radius,end)
    }
}

internal fun playbackEndTime(now:Long,position:Long,duration:Long,speed:Float):Long? {
    if(duration<=0 || !speed.isFinite() || speed<=0)return null
    val remaining=((duration-position.coerceAtLeast(0)).coerceAtLeast(0)/speed.toDouble()).toLong()
    return now+minOf(remaining,Long.MAX_VALUE-now)
}

/** #578: "Ends at" for every player look. */
@Composable
internal fun PlaybackEndTime(s:ControlsState,color:Color=Soft,fontSize:androidx.compose.ui.unit.TextUnit=12.sp) {
    if(!s.playing || s.duration<=0 || s.live)return
    val context=LocalContext.current
    val format=remember(context){DateFormat.getTimeFormat(context)}
    // Position already updates with playback; sample the clock at the same time so the end
    // estimate does not drift between timer ticks, and only format when its minute changes.
    playbackEndTime(System.currentTimeMillis(),s.position,s.duration,s.playbackSpeed)?.let {end->
        val label=remember(end/60_000,format){format.format(Date(end))}
        Text(stringResource(R.string.player_ends_at,label),color=color,fontSize=fontSize,maxLines=1)
    }
}

