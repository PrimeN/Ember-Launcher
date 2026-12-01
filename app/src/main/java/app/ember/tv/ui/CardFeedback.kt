package app.ember.tv.ui
import androidx.compose.runtime.Composable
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
internal val LocalAppFocusGlow=compositionLocalOf {true}

/** The main colour of an app's artwork for its focus glow, or null when App glow is off. */
@Composable internal fun rememberAppGlow(bitmap:android.graphics.Bitmap?):androidx.compose.ui.graphics.Color? {
    val on=LocalAppFocusGlow.current
    val fallback=Ring
    return remember(bitmap,on,fallback) {
        if(!on) null else if(bitmap==null) fallback else runCatching {
            val source=if(bitmap.config==android.graphics.Bitmap.Config.HARDWARE)bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888,false) else bitmap
            val small=android.graphics.Bitmap.createScaledBitmap(source,32,32,true)
            val pixels=IntArray(1024);small.getPixels(pixels,0,32,0,0,32,32)
            app.ember.tv.data.TilePalette.color(pixels)?.let {androidx.compose.ui.graphics.Color(it)}
        }.getOrNull() ?: fallback
    }
}
/** Tile kinds whose label underneath is hidden (#43). */
internal val LocalTileLabelsOff=compositionLocalOf {emptySet<String>()}
@Composable internal fun tileLabelShown(kind:String)=app.ember.tv.data.TileLabels.shown(LocalTileLabelsOff.current,kind)

@Composable internal fun cardPulse(enabled:Boolean):State<Float> {
    if(!enabled)return rememberUpdatedState(0f)
    return rememberInfiniteTransition(label="cardPulse").animateFloat(.12f,.85f,
        infiniteRepeatable(tween(1400,easing=FastOutSlowInEasing),RepeatMode.Reverse),label="focusOutline")
}

/** How far a row may draw into the page margin (#521): 0 = none. */
internal val LocalRowBleed=compositionLocalOf {0.dp}

/** Rows reach this far into the page margin: enough for a focused card's zoom and full glow, not to the screen edge. */
internal val ROW_BLEED=16.dp

/**
 * A row laid out [LocalRowBleed] wider on each side, so a focus zoom or glow is not cut off at the
 * page margin. Use with [bleedPadding].
 */
@Composable internal fun Modifier.screenBleed():Modifier {
    val bleed=LocalRowBleed.current
    if(bleed==0.dp)return this
    return this.layout {measurable,constraints->
        val extra=(bleed.roundToPx()*2)
        val placeable=measurable.measure(if(constraints.hasBoundedWidth)constraints.copy(minWidth=constraints.minWidth+extra,maxWidth=constraints.maxWidth+extra) else constraints)
        layout((placeable.width-extra).coerceAtLeast(0),placeable.height) {placeable.place(-bleed.roundToPx(),0)}
    }
}

/** A bleeding row's padding: its own, plus the margin it reaches into. */
@Composable internal fun bleedPadding(horizontal:androidx.compose.ui.unit.Dp,vertical:androidx.compose.ui.unit.Dp):androidx.compose.foundation.layout.PaddingValues {
    val bleed=LocalRowBleed.current
    return androidx.compose.foundation.layout.PaddingValues(horizontal=horizontal+bleed,vertical=vertical)
}
