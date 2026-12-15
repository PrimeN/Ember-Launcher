package app.ember.tv.ui

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * #759 (after Nuvio Arc's focus glints): when focus lands, a moment of light on the focused item, entering from the
 * side the move came from. Only that item redraws, and only for the moment; nothing is drawn at rest.
 */
internal object Glint {
    const val OFF = "off"
    const val SPOT = "spot"
    const val RIM = "rim"
    const val STREAK = "streak"
    val choices = listOf(OFF to "Off", SPOT to "Light spot", RIM to "Rim sweep", STREAK to "Face streak")
    fun normalize(value: String?) = choices.firstOrNull { it.first == value }?.first ?: OFF

    var style by mutableStateOf(OFF)

    /**
     * #760: one steady pace for every item, so a long row and a small tile glint alike: the light covers [distancePx]
     * at about 420 dp a second, kept between 380 and 800 ms.
     */
    fun travelMs(distancePx: Float, dp: Float): Int = (distancePx / (420f * dp) * 1000f).toInt().coerceIn(380, 800)
    fun fadeMs(style: String) = when (style) { RIM -> 250; STREAK -> 220; else -> 200 }

    // The side the last move came from: +1 moving right or down (light enters from the left), -1 moving left.
    @Volatile private var side = 1
    @Volatile private var at = 0L
    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        side = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> 1
            else -> return
        }
        at = android.os.SystemClock.uptimeMillis()
    }
    fun recentSide(): Int = if (android.os.SystemClock.uptimeMillis() - at <= 400) side else 1

    /** A point [s] px along a rounded rectangle's edge, clockwise from the end of the top-left corner. */
    fun pointAt(w: Float, h: Float, r0: Float, s0: Float): Offset {
        val r = r0.coerceIn(0f, max(0f, min(w, h) / 2f))
        val sw = w - 2 * r; val sh = h - 2 * r; val q = (PI * r / 2).toFloat()
        val length = 2 * sw + 2 * sh + 4 * q
        var s = ((s0 % length) + length) % length
        val segments = floatArrayOf(sw, q, sh, q, sw, q, sh, q)
        for (i in 0 until 8) {
            val len = segments[i]
            if (s <= len || i == 7) {
                val f = if (len > 0f) (s / len).coerceIn(0f, 1f) else 0f
                return when (i) {
                    0 -> Offset(r + s, 0f)
                    2 -> Offset(w, r + s)
                    4 -> Offset(w - r - s, h)
                    6 -> Offset(0f, h - r - s)
                    else -> {
                        val a0 = when (i) { 1 -> -PI / 2; 3 -> 0.0; 5 -> PI / 2; else -> PI }
                        val a = a0 + f * PI / 2
                        val cx = if (i == 1 || i == 3) w - r else r
                        val cy = if (i == 1 || i == 7) r else h - r
                        Offset((cx + cos(a) * r).toFloat(), (cy + sin(a) * r).toFloat())
                    }
                }
            }
            s -= len
        }
        return Offset.Zero
    }

    fun perimeter(w: Float, h: Float, r0: Float): Float {
        val r = r0.coerceIn(0f, max(0f, min(w, h) / 2f))
        return 2 * (w - 2 * r) + 2 * (h - 2 * r) + (2 * PI * r).toFloat()
    }

    /** Where the light starts: the middle of the left side (moving right) or of the right side (moving left). */
    fun startAt(w: Float, h: Float, r0: Float, side: Int): Float {
        val r = r0.coerceIn(0f, max(0f, min(w, h) / 2f))
        val sw = w - 2 * r; val sh = h - 2 * r; val q = (PI * r / 2).toFloat()
        val length = 2 * sw + 2 * sh + 4 * q
        return if (side >= 0) length - q - sh / 2f else sw + q + sh / 2f
    }

    /** Arc's easing: quick off the mark, settling gently. */
    fun ease(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).let { it * it }
}

/** The glint for one focusable: [focused] starts it; [radiusPx] is the item's corner radius. */
@Composable
internal fun Modifier.focusGlint(focused: Boolean, radiusPx: Float, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val style = Glint.style
    val render = LocalRenderOptions.current
    val still = style == Glint.OFF || LocalReduceMotion.current || !render.animationsEnabled || render.lowPower || RuntimeBudgets.pressured
    // Nothing is drawn unfocused, so only the focused item keeps a clock and an effect.
    if (still || !focused) return this
    // Elapsed milliseconds since focus landed; the drawing works out its own length from the item's size.
    val clock = remember { Animatable(Float.MAX_VALUE) }
    var side by remember { mutableStateOf(1) }
    LaunchedEffect(style) {
        side = Glint.recentSide()
        clock.snapTo(0f)
        clock.animateTo(1_100f, tween(1_100, easing = LinearEasing))
        clock.snapTo(Float.MAX_VALUE)
    }
    return drawWithCache {
        val dp = density
        // #760 (Arc's recipe): the light lives on a fine line just inside the edge, never over the face.
        val inset = 1.2f * dp
        val w = size.width - 2 * inset; val h = size.height - 2 * inset
        val r = (radiusPx - inset).coerceAtLeast(0f)
        val path = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(inset, inset, inset + w, inset + h, r, r))
        }
        val length = Glint.perimeter(w, h, r)
        val start = Glint.startAt(w, h, r, 1)
        val startLeft = Glint.startAt(w, h, r, -1)
        onDrawWithContent {
            drawContent()
            val elapsed = clock.value
            if (elapsed == Float.MAX_VALUE || w <= 0f || h <= 0f) return@onDrawWithContent
            drawGlint(style, elapsed, side, path, w, h, r, inset, length, if (side >= 0) start else startLeft, dp)
        }
    }
}

/** One lit stretch of the edge line: a soft point of light of [radius] round [at], on a line [width] wide. */
private fun DrawScope.edgeLight(path: androidx.compose.ui.graphics.Path, at: Offset, radius: Float, width: Float, alpha: Float) {
    if (alpha <= .004f || radius <= 0f) return
    val a = alpha.coerceIn(0f, 1f)
    drawPath(path, Brush.radialGradient(
        0f to Color.White.copy(alpha = a), .45f to Color.White.copy(alpha = a * .7f), 1f to Color.Transparent,
        center = at, radius = radius), style = androidx.compose.ui.graphics.drawscope.Stroke(width), blendMode = BlendMode.Plus)
}

private fun DrawScope.drawGlint(style: String, elapsed: Float, side: Int, path: androidx.compose.ui.graphics.Path,
                                w: Float, h: Float, r: Float, inset: Float, length: Float, start: Float, dp: Float) {
    val dir = if (side == 0) 1 else side
    fun at(s: Float) = Glint.pointAt(w, h, r, s).let { Offset(it.x + inset, it.y + inset) }
    // The light's size follows the outline (as Arc's), kept between sizes that read on a small tile and a long row.
    fun light(fraction: Float, min: Float, max: Float) = (length * fraction).coerceIn(min * dp, max * dp)
    when (style) {
        Glint.SPOT -> {
            // Arc's Frost: a quarter of the way round from the side you came from, a fainter twin opposite, then fade.
            val distance = (length * .26f).coerceIn(40f * dp, 240f * dp)
            val travel = Glint.travelMs(distance, dp).toFloat()
            val out = if (elapsed < travel) 1f else max(0f, 1f - (elapsed - travel) / Glint.fadeMs(style))
            if (out <= 0f) return
            val s = start + dir * distance * Glint.ease(elapsed / travel)
            val big = light(.08f, 10f, 46f)
            edgeLight(path, at(s), big, 2.2f * dp, .95f * out)
            edgeLight(path, at(s), big, 6f * dp, .16f * out)
            edgeLight(path, at(s + length / 2f), light(.055f, 8f, 32f), 1.8f * dp, .42f * out)
        }
        Glint.RIM -> {
            // Once round the whole edge with a short tail, then settles.
            val travel = Glint.travelMs(length, dp).toFloat()
            val out = if (elapsed < travel) 1f else max(0f, 1f - (elapsed - travel) / Glint.fadeMs(style))
            if (out <= 0f) return
            val head = start + dir * length * Glint.ease(elapsed / travel)
            val tail = light(.06f, 10f, 40f)
            for (j in 0 until 6) edgeLight(path, at(head - dir * j * tail * .5f), tail, 2.2f * dp, .8f * out * (1f - j / 6f))
        }
        Glint.STREAK -> {
            // A soft sheen across the face, a fixed width whatever the item's size, at the same steady pace.
            val band = (min(w, h) * .6f).coerceIn(24f * dp, 70f * dp)
            val distance = w + 2 * band
            val travel = Glint.travelMs(distance, dp).toFloat()
            val out = if (elapsed < travel) 1f else max(0f, 1f - (elapsed - travel) / Glint.fadeMs(style))
            if (out <= 0f) return
            val p = Glint.ease(elapsed / travel)
            val cx = inset + if (dir > 0) -band + distance * p else w + band - distance * p
            drawPath(path, Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = .30f * out), Color.Transparent),
                start = Offset(cx - band / 2f, inset), end = Offset(cx + band / 2f, inset + h)), blendMode = BlendMode.Plus)
            edgeLight(path, Offset(cx, inset), band, 2f * dp, .55f * out)
        }
    }
}
