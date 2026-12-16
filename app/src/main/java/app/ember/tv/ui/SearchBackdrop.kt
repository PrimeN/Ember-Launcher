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
    // Android TV (#146, #150): Google TV's slate navy and blue, not its near-white focus colour.
    val google = isModernEmber && !Ui.isDay
    val accent = when { shadow -> SearchGlow.shadowMain(Ui.isDay); google -> SearchGlow.GoogleNavy; else -> MaterialTheme.colorScheme.primary }
    val glow = if (shadow) SearchGlow.shadowStrength(Ui.isDay, Ui.isOled) else SearchGlow.strength(Ui.isDay, Ui.isOled)
    val neighbour = remember(accent, shadow, google) { when { shadow -> SearchGlow.shadowFar(Ui.isDay); google -> SearchGlow.GoogleBlue; else -> SearchGlow.neighbour(accent) } }
    Box(modifier.fillMaxSize().testTag("search_backdrop").background(base).drawWithCache {
        val reach = maxOf(size.width, size.height)
        val main = Brush.radialGradient(listOf(accent.copy(alpha = glow), Color.Transparent),
            center = Offset(size.width * .14f, size.height * .02f), radius = reach * .62f)
        val far = Brush.radialGradient(listOf(neighbour.copy(alpha = glow * .72f), Color.Transparent),
            center = Offset(size.width * .94f, size.height * .98f), radius = reach * .56f)
        val haze = Brush.radialGradient(listOf(accent.copy(alpha = glow * .30f), Color.Transparent),
            center = Offset(size.width * .62f, size.height * .38f), radius = reach * .42f)
        // Settles into the page colour at the bottom so the last row of results stays calm.
        val floor = Brush.verticalGradient(0f to Color.Transparent, .72f to Color.Transparent, 1f to base.copy(alpha = .50f))
        // #764: the four full-screen gradients are painted once into a small picture that is stretched each frame.
        // The picture is painted by the CPU, so it is tiny (the glows are soft, so stretching it shows nothing) and
        // shared: a backdrop that comes and goes behind focus moves reuses it instead of painting it again.
        val full = size
        val key = listOf(full.width.toInt(), full.height.toInt(), accent, neighbour, glow, base)
        val picture = SearchGlow.picture(key) {
            val w = (full.width / SearchGlow.SHRINK).toInt().coerceAtLeast(1); val h = (full.height / SearchGlow.SHRINK).toInt().coerceAtLeast(1)
            androidx.compose.ui.graphics.ImageBitmap(w, h).also { out ->
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection,
                    androidx.compose.ui.graphics.Canvas(out), androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())) {
                    // #787: each gradient covers the whole page (in page coordinates), then the scale fits it to the picture.
                    scale(1f / SearchGlow.SHRINK, 1f / SearchGlow.SHRINK, Offset.Zero) {
                        drawRect(main, size = full); drawRect(far, size = full); drawRect(haze, size = full); drawRect(floor, size = full)
                    }
                }
            }
        }
        onDrawBehind {
            drawImage(picture, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            // #845: the stretched picture is smooth but 8-bit; fine noise keeps dark fades from showing stripes.
            drawRect(GradientDither.brush)
        }
    })
}

internal object SearchGlow {
    /** The glow picture is a tenth of the page each way: soft gradients stretch without visible steps. */
    const val SHRINK = 10f
    private var cachedKey: Any? = null
    private var cached: androidx.compose.ui.graphics.ImageBitmap? = null

    fun picture(key: Any, paint: () -> androidx.compose.ui.graphics.ImageBitmap): androidx.compose.ui.graphics.ImageBitmap {
        cached?.takeIf { key == cachedKey }?.let { return it }
        return paint().also { cached = it; cachedKey = key }
    }

    /** Day keeps the tint light; OLED stays close to black; Night carries the most colour. */
    fun strength(day: Boolean, oled: Boolean): Float = when { day -> .16f; oled -> .20f; else -> .30f }

    /** Android TV's glows, after Google TV's panels (#146, #150): navy, not violet. */
    val GoogleNavy = Color(0xFF3A5488)
    val GoogleBlue = Color(0xFF2F62C8)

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
