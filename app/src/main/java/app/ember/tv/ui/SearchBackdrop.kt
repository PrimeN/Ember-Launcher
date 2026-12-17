package app.ember.tv.ui

import androidx.compose.ui.graphics.drawscope.scale

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.tv.material3.MaterialTheme

/**
 * Search's own background (#120): soft glows in the theme's accent (and a neighbouring hue) over the
 * page colour, instead of the focused title's artwork. Static gradients only: no blur pass, no
 * animation and no image, so it costs nothing while scrolling results on a low-end TV.
 */
@Composable
internal fun SearchBackdrop(modifier: Modifier = Modifier) {
    val base = Ink
    // Charcoal (#139): neutral charcoal and grey, darker, and no hue turned round the wheel.
    val shadow = isShadowEmber
    // Android TV (#146, #150): slate navy and blue, not its near-white focus colour.
    val google = isModernEmber && !Ui.isDay
    val accent = when { shadow -> SearchGlow.shadowMain(Ui.isDay); google -> SearchGlow.SlateNavy; else -> MaterialTheme.colorScheme.primary }
    val glow = if (shadow) SearchGlow.shadowStrength(Ui.isDay, Ui.isOled) else SearchGlow.strength(Ui.isDay, Ui.isOled)
    val neighbour = remember(accent, shadow, google) { when { shadow -> SearchGlow.shadowFar(Ui.isDay); google -> SearchGlow.SlateBlue; else -> SearchGlow.neighbour(accent) } }
    // #882: the glows are drawn at full resolution by the graphics chip, with dithering, into the
    // backdrop's own cached layer: smooth at any size, drawn once and then only composited. (A small
    // picture stretched across the screen, with a fixed noise over it, showed as dots and spots.)
    Box(modifier.fillMaxSize().testTag("search_backdrop").background(base)
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithCache {
            val reach = maxOf(size.width, size.height)
            fun radial(colour: Color, x: Float, y: Float, radius: Float) = android.graphics.Paint().apply {
                isDither = true
                shader = android.graphics.RadialGradient(x, y, radius, colour.toArgb(), colour.copy(alpha = 0f).toArgb(), android.graphics.Shader.TileMode.CLAMP)
            }
            val main = radial(accent.copy(alpha = glow), size.width * .14f, size.height * .02f, reach * .62f)
            val far = radial(neighbour.copy(alpha = glow * .72f), size.width * .94f, size.height * .98f, reach * .56f)
            val haze = radial(accent.copy(alpha = glow * .30f), size.width * .62f, size.height * .38f, reach * .42f)
            // Settles into the page colour at the bottom so the last row of results stays calm.
            val floor = android.graphics.Paint().apply {
                isDither = true
                shader = android.graphics.LinearGradient(0f, size.height * .72f, 0f, size.height,
                    base.copy(alpha = 0f).toArgb(), base.copy(alpha = .50f).toArgb(), android.graphics.Shader.TileMode.CLAMP)
            }
            val paints = listOf(main, far, haze, floor)
            onDrawBehind {
                drawIntoCanvas { canvas -> paints.forEach { canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, it) } }
            }
        })
}

internal object SearchGlow {
    /** Day keeps the tint light; OLED stays close to black; Night carries the most colour. */
    fun strength(day: Boolean, oled: Boolean): Float = when { day -> .16f; oled -> .20f; else -> .30f }

    /** Android TV's glows (#146, #150): navy, not violet. */
    val SlateNavy = Color(0xFF3A5488)
    val SlateBlue = Color(0xFF2F62C8)

    /** Charcoal's glows: charcoal greys, a little lighter than the page at night, darker by day. */
    fun shadowMain(day: Boolean) = if (day) Color(0xFF8A9099) else Color(0xFF5B5F66)
    fun shadowFar(day: Boolean) = if (day) Color(0xFFA7ACB3) else Color(0xFF3F4247)
    fun shadowStrength(day: Boolean, oled: Boolean): Float = when { day -> .14f; oled -> .16f; else -> .24f }

    /** The accent turned a little round the colour wheel, so the two glows read as one gentle wash. */
    fun neighbour(accent: Color, degrees: Float = 38f): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
        hsv[0] = (hsv[0] + degrees + 360f) % 360f
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}
