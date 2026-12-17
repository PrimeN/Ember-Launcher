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
 * #844: a row fades out over its last [fraction] of width, so it reads as going on past the screen.
 * #862: the row keeps its own recorded layer, so a page scrolling up or down only moves it.
 * #901: only the faded strip goes through a separate small layer. The rest of the row draws straight
 * to the screen, so a row that changes on every frame (scrolling sideways, the focus pulse, a moving
 * cover) no longer repaints its whole width offscreen and then again on screen.
 */
/** The share of a row's width its trailing edge fades over. */
internal const val EDGE_FADE_FRACTION = .05f

internal fun Modifier.trailingEdgeFade(fraction: Float = EDGE_FADE_FRACTION, more: () -> Boolean = { true }): Modifier =
    graphicsLayer { }
        .drawWithCache {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val strip = size.width * fraction
            val start = if (rtl) 0f else size.width - strip
            val fade = Brush.horizontalGradient(
                if (rtl) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent),
                startX = start, endX = start + strip,
            )
            val stripRect = Rect(start, 0f, start + strip, size.height)
            val layerPaint = Paint()
            onDrawWithContent {
                // #854: a row that ends on screen is not faded.
                if (strip < 1f || !more()) { drawContent(); return@onDrawWithContent }
                // The row as before, clipped to its own height, except the strip.
                clipRect(left = if (rtl) strip else 0f, top = 0f, right = if (rtl) size.width else start, bottom = size.height) {
                    this@onDrawWithContent.drawContent()
                }
                drawIntoCanvas { it.saveLayer(stripRect, layerPaint) }
                clipRect(stripRect.left, stripRect.top, stripRect.right, stripRect.bottom) { this@onDrawWithContent.drawContent() }
                drawRect(fade, topLeft = stripRect.topLeft, size = stripRect.size, blendMode = BlendMode.DstIn)
                drawIntoCanvas { it.restore() }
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
