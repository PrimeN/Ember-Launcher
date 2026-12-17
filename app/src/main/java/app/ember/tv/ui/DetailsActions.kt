package app.ember.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.tv.material3.MaterialTheme

@Composable
private fun inlineDetailsTextStyle(secondary:Boolean=false):TextStyle = MaterialTheme.typography.bodyMedium.copy(
    fontSize=if(secondary)TvTokens.Type.Detail.sp else TvTokens.Type.Compact.sp,
    lineHeight=if(secondary)14.sp else 18.sp,
    fontWeight=if(secondary)FontWeight.Normal else FontWeight.SemiBold,
    platformStyle=PlatformTextStyle(includeFontPadding=false))

/** Glass stays visible at rest; focus and saved states use the navigation palette. */
internal fun detailsActionFill(enabled:Boolean,focused:Boolean,selected:Boolean,focusColor:Color,selectionColor:Color):Color=when {
    !enabled -> Color.Transparent
    focused -> focusColor
    selected -> selectionColor
    else -> Color.Transparent
}

/** Small labels do not inherit a wide fixed CTA; long details still fit within a sensible cap. */
internal fun detailsActionWidth(label:Dp,detail:Dp,icon:Boolean):Dp =
    maxOf(label + if(icon)54.dp else 24.dp, detail + 24.dp, 72.dp).coerceAtMost(224.dp)

/** #332: room for the source's name beside the label, so it is not cut to a few letters. */
internal val INLINE_ACTION_MAX=360.dp

/** Primary labels always fit; source details use the remaining space on the same line. */
internal fun inlineDetailsActionWidth(label:Dp,detail:Dp,icon:Boolean,cap:Dp=INLINE_ACTION_MAX):Dp {
    val primary=maxOf(label + if(icon)54.dp else 24.dp,72.dp)
    return maxOf(primary,minOf(primary + if(detail>0.dp)detail+8.dp else 0.dp,cap))
}

/** #332: the widest the Play button may grow while every other action stays on screen (never under the old 224dp). */
internal fun playActionCap(available:Dp,others:Dp,gaps:Int):Dp =
    (available - others - 10.dp*gaps).coerceIn(224.dp,INLINE_ACTION_MAX)

@Composable
private fun measuredDetailsActionWidth(label:String,detail:String?,icon:Boolean,cap:Dp=INLINE_ACTION_MAX):Dp {
    val measurer=androidx.compose.ui.text.rememberTextMeasurer()
    val density=androidx.compose.ui.platform.LocalDensity.current
    val primaryStyle=inlineDetailsTextStyle()
    val secondaryStyle=inlineDetailsTextStyle(true)
    return with(density) {
        val primary=measurer.measure(label,primaryStyle,softWrap=false,maxLines=1).size.width.toDp()
        val secondary=detail?.let {measurer.measure(it,secondaryStyle,softWrap=false,maxLines=1).size.width.toDp()} ?: 0.dp
        inlineDetailsActionWidth(primary,secondary,icon,cap)
    }
}

/** Shared glass styling; labels stay sharp and only the sampled artwork is blurred. */
@Suppress("ModifierParameter") // Callers pass label/icon/text positionally; modifier stays a named argument.
@Composable
internal fun DetailsActionButton(
    label:String, icon:ImageVector?=null, text:String?=null, detail:String?=null,
    selected:Boolean=false, enabled:Boolean=true, width:Dp=56.dp, minHeight:Dp=42.dp, compact:Boolean=false, inline:Boolean=false, modifier:Modifier=Modifier,
    /** #693: a rounded rectangle of this radius instead of the interface's pill. */
    cornerRadius:Int?=null, onClick:()->Unit,
) {
    var focused by remember {mutableStateOf(false)}
    val compactHeight=maxOf(minHeight,with(androidx.compose.ui.platform.LocalDensity.current){32.sp.toDp()}+10.dp)
    val inlineHeight=maxOf(minHeight,with(androidx.compose.ui.platform.LocalDensity.current){18.sp.toDp()}+12.dp)
    val hasDetail=!detail.isNullOrBlank()
    val primary=isEmberX && text!=null && icon==Icons.Outlined.PlayArrow
    val foreground=if(!enabled)DisabledInk else if(primary)Color.Black else if(focused)OnPillColor else Fg
    // Primary stays light, but focus must still read without the zoom (reduced motion or low power).
    val fill=if(primary && enabled)(if(focused)Color.White else Color.White.copy(alpha=.74f)) else detailsActionFill(enabled,focused,selected,PillColor,WashHi)
    val shape=cornerRadius?.let {androidx.compose.foundation.shape.RoundedCornerShape(it.dp)}
        ?: if(isEmberX)androidx.compose.foundation.shape.RoundedCornerShape(14.dp) else CircleShape
    // #695: with the title's colour on, the focused Ember-page button glows in it.
    val glow=LocalArtworkAccent.current?.takeIf {cornerRadius!=null && focused && enabled}
    Focusable(onClick={if(enabled)onClick()},enabled=enabled,modifier=modifier.width(width)
        .then(if(glow!=null)Modifier.shadow(18.dp,shape,clip=false,ambientColor=glow,spotColor=glow) else Modifier).then(when {inline->Modifier.height(inlineHeight);compact->Modifier.height(compactHeight);else->Modifier.heightIn(min=minHeight)})
        .onFocusChanged {focused=it.isFocused}.semantics {
            contentDescription=label
            if(selected)this.selected=true
            if(!enabled)disabled()
        },radius=cornerRadius ?: if(isEmberX)14 else TvTokens.Shape.Pill,container=Color.Transparent,focusedContainer=Color.Transparent,
        focusedContent=foreground,outline=false,focusedScale=TvTokens.Focus.Control) {
        FrostedPill(Modifier.fillMaxWidth(),shape) {
            if(inline) {
                Row(Modifier.fillMaxWidth().height(inlineHeight).navigationGlass(shape).background(fill,shape)
                    .padding(horizontal=if(text==null)10.dp else 12.dp,vertical=6.dp),
                    horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    icon?.let {Icon(it,null,tint=foreground,modifier=Modifier.size(22.dp))}
                    if(text!=null) {
                        if(icon!=null)Spacer(Modifier.width(8.dp))
                        Text(text,color=foreground,fontSize=TvTokens.Type.Compact.sp,lineHeight=18.sp,fontWeight=FontWeight.SemiBold,
                            maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis,
                            style=inlineDetailsTextStyle())
                        detail?.takeIf(String::isNotBlank)?.let {
                            Spacer(Modifier.width(8.dp))
                            Text(it,color=foreground.copy(alpha=.8f),fontSize=TvTokens.Type.Detail.sp,lineHeight=14.sp,
                                maxLines=1,softWrap=false,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f),
                                style=inlineDetailsTextStyle(true))
                        }
                    }
                }
            } else {
            Column(Modifier.fillMaxWidth().navigationGlass(shape).background(fill,shape)
                .then(if(compact)Modifier.fillMaxHeight() else Modifier.heightIn(min=minHeight))
                .padding(horizontal=if(compact)10.dp else if(text==null)10.dp else 12.dp,vertical=if(compact)4.dp else 6.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    icon?.let {Icon(it,null,tint=foreground,modifier=Modifier.size(if(compact)18.dp else 22.dp))}
                    if(text!=null) {
                        if(icon!=null)Spacer(Modifier.width(if(compact)6.dp else 8.dp))
                        Text(text,color=foreground,fontSize=if(compact)12.sp else TvTokens.Type.Compact.sp,lineHeight=if(compact)16.sp else 18.sp,fontWeight=FontWeight.SemiBold,
                            textAlign=TextAlign.Center,maxLines=if(compact && hasDetail)1 else 2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false),
                            style=TextStyle(fontFamily = EmberFont, platformStyle=PlatformTextStyle(includeFontPadding=false)))
                    }
                }
                detail?.takeIf(String::isNotBlank)?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(it,color=foreground.copy(alpha=.8f),fontSize=TvTokens.Type.Caption.sp,lineHeight=14.sp,textAlign=TextAlign.Center,
                        maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth(),
                        style=TextStyle(fontFamily = EmberFont, platformStyle=PlatformTextStyle(includeFontPadding=false)))
                }
            }
            }
        }
    }
}

/** Play and Trailer lead a single action strip; icon actions follow on the right. */
@Composable
internal fun DetailsActions(
    saved:Boolean,watched:Boolean,canMarkWatched:Boolean,playback:DetailsPlaybackPresentation,trailer:Boolean,
    first:FocusRequester,onWatched:()->Unit,onSaved:()->Unit,onMore:()->Unit,
    onPlay:()->Unit,onTrailer:()->Unit,modifier:Modifier=Modifier,
) {
    // Removing the focused Trailer button reports a focus loss first; only a loss while it is still shown counts.
    var trailerFocused by remember {mutableStateOf(false)}
    val trailerShown by rememberUpdatedState(trailer)
    LaunchedEffect(trailer) {if(!trailer && trailerFocused){trailerFocused=false;runCatching {first.requestFocus()}}}
    val actionHeight=maxOf(42.dp,with(androidx.compose.ui.platform.LocalDensity.current){18.sp.toDp()}+12.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val trailerWidth=measuredDetailsActionWidth("Trailer",null,false)
    val others=(if(trailer)trailerWidth else 0.dp)+actionHeight*3
    val playWidth=measuredDetailsActionWidth(playback.label,playback.detail,true,
        if(maxWidth==Dp.Infinity)INLINE_ACTION_MAX else playActionCap(maxWidth,others,if(trailer)4 else 3))
    // Reaches a little into the margin, so the first button's focus zoom isn't cut off on the left.
    val actionsScroll = rememberScrollState()
    Row(Modifier.screenBleed(actionsScroll).horizontalScroll(actionsScroll).padding(horizontal=LocalRowBleed.current).focusGroup(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
        DetailsActionButton(listOfNotNull(playback.label,playback.detail).joinToString(" · "),Icons.Outlined.PlayArrow,
            text=playback.label,detail=playback.detail,enabled=playback.enabled,width=playWidth,minHeight=actionHeight,inline=true,
            modifier=if(playback.enabled)Modifier.focusRequester(first) else Modifier,onClick=onPlay)
        if(trailer)DetailsActionButton("Play trailer",text="Trailer",width=trailerWidth,minHeight=actionHeight,inline=true,
            modifier=Modifier.onFocusChanged {if(it.isFocused)trailerFocused=true else if(trailerShown)trailerFocused=false},onClick=onTrailer)
        DetailsActionButton(if(!canMarkWatched)"Select an episode before marking watched" else if(watched)"Mark as unwatched" else "Mark as watched",
            // #188: watched shows as a filled eye on a filled button; the line that used to mark it is gone.
            if(watched)Icons.Filled.Visibility else Icons.Outlined.Visibility,
            selected=watched,enabled=canMarkWatched,width=actionHeight,minHeight=actionHeight,inline=true,onClick=onWatched)
        DetailsActionButton(if(saved)"Remove from watchlist" else "Add to watchlist",if(saved)Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
            selected=saved,width=actionHeight,minHeight=actionHeight,inline=true,
            modifier=if(playback.enabled)Modifier else Modifier.focusRequester(first),onClick=onSaved)
        DetailsActionButton("About and more",Icons.Outlined.MoreHoriz,width=actionHeight,minHeight=actionHeight,inline=true,onClick=onMore)
    }
    }
}

/** #694: the Ember page's corner radius, shared by its buttons and the ratings pill. */
internal const val HERO_BUTTON_RADIUS = 19

/**
 * #690: the Ember page's buttons, Apple TV style. Two rows of the same width: Trailer (as wide as two buttons),
 * Watched, Watchlist and More on top; one large Play below.
 */
@Composable
internal fun DetailsHeroActions(
    saved:Boolean,watched:Boolean,canMarkWatched:Boolean,playback:DetailsPlaybackPresentation,trailer:Boolean,
    first:FocusRequester,onWatched:()->Unit,onSaved:()->Unit,onMore:()->Unit,
    onPlay:()->Unit,onTrailer:()->Unit,radius:Int=HERO_BUTTON_RADIUS,modifier:Modifier=Modifier,
) {
    // Removing the focused Trailer button reports a focus loss first; only a loss while it is still shown counts.
    var trailerFocused by remember {mutableStateOf(false)}
    val trailerShown by rememberUpdatedState(trailer)
    LaunchedEffect(trailer) {if(!trailer && trailerFocused){trailerFocused=false;runCatching {first.requestFocus()}}}
    val h=maxOf(42.dp,with(androidx.compose.ui.platform.LocalDensity.current){18.sp.toDp()}+12.dp)
    Column(modifier.focusGroup(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().focusGroup(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            if(trailer)DetailsActionButton("Play trailer",text="Trailer",width=h,minHeight=h,inline=true,cornerRadius=radius,
                modifier=Modifier.weight(2f).onFocusChanged {if(it.isFocused)trailerFocused=true else if(trailerShown)trailerFocused=false},onClick=onTrailer)
            DetailsActionButton(if(!canMarkWatched)"Select an episode before marking watched" else if(watched)"Mark as unwatched" else "Mark as watched",
                if(watched)Icons.Filled.Visibility else Icons.Outlined.Visibility,
                selected=watched,enabled=canMarkWatched,width=h,minHeight=h,inline=true,cornerRadius=radius,modifier=Modifier.weight(1f),onClick=onWatched)
            DetailsActionButton(if(saved)"Remove from watchlist" else "Add to watchlist",if(saved)Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                selected=saved,width=h,minHeight=h,inline=true,cornerRadius=radius,
                modifier=Modifier.weight(1f).then(if(playback.enabled)Modifier else Modifier.focusRequester(first)),onClick=onSaved)
            DetailsActionButton("About and more",Icons.Outlined.MoreHoriz,width=h,minHeight=h,inline=true,cornerRadius=radius,modifier=Modifier.weight(1f),onClick=onMore)
        }
        DetailsActionButton(listOfNotNull(playback.label,playback.detail).joinToString(" · "),Icons.Outlined.PlayArrow,
            text=playback.label,detail=playback.detail,enabled=playback.enabled,width=h,minHeight=h,inline=true,cornerRadius=radius,
            modifier=Modifier.fillMaxWidth().then(if(playback.enabled)Modifier.focusRequester(first) else Modifier),onClick=onPlay)
    }
}
