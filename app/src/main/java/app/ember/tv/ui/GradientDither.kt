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
import androidx.compose.ui.graphics.ImageShader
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
 * #844: a row fades out over its last [fraction] of width, as Google TV's rows do, so it reads as
 * going on past the screen. Only the thin strip at the trailing edge is drawn through a layer; the
 * rest of the row draws as before, so this costs a sliver, not a full-row layer.
 */
/** The share of a row's width its trailing edge fades over. */
internal const val EDGE_FADE_FRACTION = .05f

internal fun Modifier.trailingEdgeFade(fraction: Float = EDGE_FADE_FRACTION, more: () -> Boolean = { true }): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val strip = size.width * fraction
    // Focused cards scale up past the row's height; keep their tops and bottoms inside the strip.
    val reach = 48.dp.toPx()
    val start = if (rtl) 0f else size.width - strip
    val end = start + strip
    val fade = Brush.horizontalGradient(
        if (rtl) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent),
        startX = start, endX = end,
    )
    val layer = Paint()
    val bounds = Rect(start, -reach, end, size.height + reach)
    val far = size.width * 4f + reach
    onDrawWithContent {
        // #854: a row that ends on screen is not faded.
        if (strip < 1f || !more()) { drawContent(); return@onDrawWithContent }
        // Everything but the strip, as usual.
        if (rtl) clipRect(left = end, top = -far, right = far, bottom = far) { this@onDrawWithContent.drawContent() }
        else clipRect(left = -far, top = -far, right = start, bottom = far) { this@onDrawWithContent.drawContent() }
        // The strip, faded to nothing at the edge.
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, layer)
            clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) { this@onDrawWithContent.drawContent() }
            drawRect(fade, topLeft = Offset(start, bounds.top), size = Size(strip, bounds.height), blendMode = BlendMode.DstIn)
            canvas.restore()
        }
    }
}
