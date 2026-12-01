package app.ember.tv.ui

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
