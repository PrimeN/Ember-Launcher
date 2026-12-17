package app.ember.tv.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * #845: a fine, fixed noise laid over smooth colour fades, as Google TV does with its backdrops, so an
 * 8-bit TV panel shows no stripes in dark gradients. Each pixel gains at most two shades: invisible
 * as noise, enough to break up the steps. One small tile, repeated, so it costs one textured rectangle.
 */
internal object GradientDither {
    private const val TILE = 64
    val brush: ShaderBrush by lazy {
        val random = java.util.Random(845)
        val pixels = IntArray(TILE * TILE) { (random.nextInt(3) shl 24) or 0xFFFFFF }
        val bitmap = android.graphics.Bitmap.createBitmap(pixels, TILE, TILE, android.graphics.Bitmap.Config.ARGB_8888)
        ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

/** Draws [GradientDither] over this element's own drawing. */
internal fun Modifier.gradientDither(): Modifier = drawWithContent { drawContent(); drawRect(GradientDither.brush) }

/**
 * #844: a row fades out over its last [fraction] of width, so it reads as going on past the screen.
 * #862: the row draws into its own cached layer, faded once. A page scrolling up or down then only
 * moves the finished picture; it is redrawn only when the row itself changes. (Fading a strip on
 * every frame made the media page stutter.)
 */
/** The share of a row's width its trailing edge fades over. */
internal const val EDGE_FADE_FRACTION = .05f

internal fun Modifier.trailingEdgeFade(fraction: Float = EDGE_FADE_FRACTION, more: () -> Boolean = { true }): Modifier =
    graphicsLayer { compositingStrategy = if (more()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithCache {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val strip = size.width * fraction
            val start = if (rtl) 0f else size.width - strip
            val fade = Brush.horizontalGradient(
                if (rtl) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent),
                startX = start, endX = start + strip,
            )
            onDrawWithContent {
                drawContent()
                // #854: a row that ends on screen is not faded.
                if (strip >= 1f && more()) drawRect(fade, topLeft = Offset(start, 0f), size = Size(strip, size.height), blendMode = BlendMode.DstIn)
            }
        }

/**
 * #866: a scrolling strip fades out over [length] at each edge it continues past, and not at all
 * when everything fits. Drawn through the strip's own layer only while it overflows.
 */
internal fun Modifier.overflowFade(scroll: androidx.compose.foundation.ScrollState, length: androidx.compose.ui.unit.Dp = 80.dp): Modifier =
    graphicsLayer { compositingStrategy = if (scroll.canScrollBackward || scroll.canScrollForward) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithContent {
            drawContent()
            val fade = minOf(length.toPx(), size.width / 3f)
            val rtl = layoutDirection == LayoutDirection.Rtl
            // In right-to-left the strip starts at the right edge.
            val atStart = scroll.canScrollBackward; val atEnd = scroll.canScrollForward
            val leftOpen = if (rtl) atEnd else atStart
            val rightOpen = if (rtl) atStart else atEnd
            if (leftOpen) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade),
                size = Size(fade, size.height), blendMode = BlendMode.DstIn)
            if (rightOpen) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
                topLeft = Offset(size.width - fade, 0f), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
