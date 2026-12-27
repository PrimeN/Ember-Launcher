package app.ember.tv.ui

import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import app.ember.tv.data.CardFocusStyle

internal val LocalCardFocusStyle=compositionLocalOf {CardFocusStyle.SUBTLE}
/** #417: tint card focus with the title's own colour. */
internal val LocalTitleFocusColours=compositionLocalOf {false}
/** A focused app tile glows in its own colour. */
internal val LocalAppFocusGlow=compositionLocalOf {false}

/** The main colour of an app's artwork for its focus glow, or null when App glow is off. */
@Composable internal fun rememberAppGlow(bitmap:android.graphics.Bitmap?):androidx.compose.ui.graphics.Color? {
    val on=LocalAppFocusGlow.current
    val fallback=Ring
    if(!on) return null
    if(bitmap==null) return fallback
    // Sampled once per bitmap, off the main thread; the accent stands in until it is ready, as for artwork without one.
    val sampled by produceState(AppGlowCache.get(bitmap),bitmap) {
        if(value==null) value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {AppGlowCache.sample(bitmap)}
    }
    return sampled?.takeIf {it!=androidx.compose.ui.graphics.Color.Unspecified} ?: fallback
}

/** App glow colours by bitmap; [androidx.compose.ui.graphics.Color.Unspecified] marks artwork with no usable colour. */
internal object AppGlowCache {
    private val colours=android.util.LruCache<android.graphics.Bitmap,androidx.compose.ui.graphics.Color>(256)
    fun get(bitmap:android.graphics.Bitmap):androidx.compose.ui.graphics.Color?=colours.get(bitmap)
    fun sample(bitmap:android.graphics.Bitmap):androidx.compose.ui.graphics.Color {
        val colour=runCatching {
            val source=if(bitmap.config==android.graphics.Bitmap.Config.HARDWARE)bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888,false) else bitmap
            // The copy and the sample are this call's own; the app's bitmap stays on screen.
            val small=android.graphics.Bitmap.createScaledBitmap(source,32,32,true)
            try {
                val pixels=IntArray(1024);small.getPixels(pixels,0,32,0,0,32,32)
                app.ember.tv.data.TilePalette.color(pixels)?.let {androidx.compose.ui.graphics.Color(it)}
            } finally {
                if(small!==bitmap)small.recycle()
                if(source!==bitmap && source!==small)source.recycle()
            }
        }.getOrNull() ?: androidx.compose.ui.graphics.Color.Unspecified
        colours.put(bitmap,colour)
        return colour
    }
}
/** Tile kinds whose label underneath is hidden (#43). */
internal val LocalTileLabelsOff=compositionLocalOf {emptySet<String>()}
@Composable internal fun tileLabelShown(kind:String)=app.ember.tv.data.TileLabels.shown(LocalTileLabelsOff.current,kind)

/**
 * #885: the focused card's pulsing ring. It sits just outside the card with a small gap, and its
 * brightness eases between full and a tenth over 1.6 s each way. Moving focus to the next card
 * within 0.4 s carries the pulse on from where it was instead of starting it again.
 */
internal object PulseClock {
    const val HALF_MS = 1600L
    const val FLOOR = 25f / 255f
    private var start = -1L
    private var last = -1L
    /** How long the pulse has run, keeping its place across quick focus moves. */
    fun elapsed(now: Long): Long {
        if (start < 0 || now - last > 400L) start = now
        last = now
        return now - start
    }
    /** Full at the start, easing in and out to [FLOOR] and back. */
    fun alpha(elapsed: Long): Float {
        val cycle = elapsed % (HALF_MS * 2)
        val t = if (cycle < HALF_MS) cycle.toFloat() / HALF_MS else (HALF_MS * 2 - cycle).toFloat() / HALF_MS
        val eased = (kotlin.math.cos((t + 1f) * kotlin.math.PI).toFloat() / 2f) + .5f
        return 1f - eased * (1f - FLOOR)
    }
}

/** Draws the pulsing ring around this card, outside its edge, at the card's focused scale. */
@Composable
internal fun Modifier.pulseRing(color: Color, radiusPx: Float, scale: Float): Modifier {
    val alpha = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { now -> alpha.floatValue = PulseClock.alpha(PulseClock.elapsed(now)) }
    }
    return drawWithContent {
        drawContent()
        val stroke = 3.dp.toPx(); val gap = 3.dp.toPx()
        val grow = (size.width * (scale - 1f) / 2f).coerceAtLeast(0f)
        val growY = (size.height * (scale - 1f) / 2f).coerceAtLeast(0f)
        val outX = grow + gap + stroke / 2f; val outY = growY + gap + stroke / 2f
        drawRoundRect(
            color = color.copy(alpha = alpha.floatValue),
            topLeft = Offset(-outX, -outY),
            size = Size(size.width + outX * 2f, size.height + outY * 2f),
            cornerRadius = CornerRadius(radiusPx * scale + gap + stroke / 2f),
            style = Stroke(stroke),
        )
    }
}

/** How far a row may draw into the page margin (#521): 0 = none. */
internal val LocalRowBleed=compositionLocalOf {0.dp}

/**
 * #880: rows reach across the whole page margin to the screen's edges, so a row that scrolls shows the
 * cards on either side running off the screen.
 */
internal val ROW_BLEED=TvTokens.Space.Page.dp

/**
 * A row laid out [LocalRowBleed] wider on each side, so a focus zoom or glow is not cut off at the
 * page margin. Use with [bleedPadding].
 */
@Composable internal fun Modifier.screenBleed(scroll:androidx.compose.foundation.gestures.ScrollableState?=null):Modifier {
    val bleed=LocalRowBleed.current
    // #854: the edge fades only while there is more of the row beyond it.
    val more:()->Boolean = if(scroll==null) ({false}) else ({scroll.canScrollForward})
    // #925: and the leading edge once the row has scrolled past its start.
    val back:()->Boolean = if(scroll==null) ({false}) else ({scroll.canScrollBackward})
    if(bleed==0.dp)return this.edgeFade(before=back,after=more)
    return this.layout {measurable,constraints->
        val extra=(bleed.roundToPx()*2)
        val placeable=measurable.measure(if(constraints.hasBoundedWidth)constraints.copy(minWidth=constraints.minWidth+extra,maxWidth=constraints.maxWidth+extra) else constraints)
        layout((placeable.width-extra).coerceAtLeast(0),placeable.height) {placeable.place(-bleed.roundToPx(),0)}
    }.edgeFade(before=back,after=more)
}

/** A LazyRow that bleeds into the page margin and fades its trailing edge while more of it lies beyond. */
@Composable internal fun BleedLazyRow(
    modifier:Modifier=Modifier,
    state:androidx.compose.foundation.lazy.LazyListState=androidx.compose.foundation.lazy.rememberLazyListState(),
    contentPadding:androidx.compose.foundation.layout.PaddingValues=androidx.compose.foundation.layout.PaddingValues(0.dp),
    horizontalArrangement:androidx.compose.foundation.layout.Arrangement.Horizontal=androidx.compose.foundation.layout.Arrangement.Start,
    verticalAlignment:androidx.compose.ui.Alignment.Vertical=androidx.compose.ui.Alignment.Top,
    content:androidx.compose.foundation.lazy.LazyListScope.()->Unit,
) = androidx.compose.foundation.lazy.LazyRow(
    // #931: coming back up or down into the row returns to the card last focused in it, as in Home's
    // media rows, instead of whichever card happens to be nearest.
    // #931: its ends hold focus.
    modifier.rowEnds().screenBleed(state).focusRestorer(),state=state,contentPadding=contentPadding,
    horizontalArrangement=horizontalArrangement,verticalAlignment=verticalAlignment,content=content)

/** A bleeding row's padding: its own, plus the margin it reaches into. */
@Composable internal fun bleedPadding(horizontal:androidx.compose.ui.unit.Dp,vertical:androidx.compose.ui.unit.Dp):androidx.compose.foundation.layout.PaddingValues {
    val bleed=LocalRowBleed.current
    return androidx.compose.foundation.layout.PaddingValues(horizontal=horizontal+bleed,vertical=vertical)
}
