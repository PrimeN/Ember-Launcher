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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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

    fun travelMs(style: String) = when (style) { RIM -> 900; STREAK -> 480; else -> 650 }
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

    fun ease(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)
}

/** The glint for one focusable: [focused] starts it; [radiusPx] is the item's corner radius. */
@Composable
internal fun Modifier.focusGlint(focused: Boolean, radiusPx: Float, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val style = Glint.style
    val render = LocalRenderOptions.current
    val still = style == Glint.OFF || LocalReduceMotion.current || !render.animationsEnabled || render.lowPower || RuntimeBudgets.pressured
    if (still) return this
    val clock = remember { Animatable(1f) }
    var side by remember { mutableStateOf(1) }
    val total = Glint.travelMs(style) + Glint.fadeMs(style)
    LaunchedEffect(focused, style) {
        if (focused) {
            side = Glint.recentSide()
            clock.snapTo(0f)
            clock.animateTo(1f, tween(total, easing = LinearEasing))
        } else clock.snapTo(1f)
    }
    return clip(shape).drawWithContent {
        drawContent()
        val elapsed = clock.value * total
        if (!focused || clock.value >= 1f) return@drawWithContent
        drawGlint(style, elapsed, side, radiusPx)
    }
}

private fun DrawScope.spot(at: Offset, radius: Float, alpha: Float) {
    if (alpha <= .004f || radius <= 0f) return
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = alpha.coerceIn(0f, 1f)), Color.Transparent), at, radius),
        radius, at, blendMode = BlendMode.Plus)
}

private fun DrawScope.drawGlint(style: String, elapsed: Float, side: Int, radiusPx: Float) {
    val w = size.width; val h = size.height
    if (w <= 0f || h <= 0f) return
    val travel = Glint.travelMs(style).toFloat(); val fade = Glint.fadeMs(style).toFloat()
    val t = Glint.ease(elapsed / travel)
    val out = if (elapsed < travel) 1f else max(0f, 1f - (elapsed - travel) / fade)
    if (out <= 0f) return
    val dir = if (side == 0) 1 else side
    val length = Glint.perimeter(w, h, radiusPx)
    val start = Glint.startAt(w, h, radiusPx, dir)
    val unit = min(w, h)
    when (style) {
        Glint.SPOT -> {
            val s = start + dir * length * .26f * t
            val p = Glint.pointAt(w, h, radiusPx, s)
            spot(p, unit * .55f, .95f * out)
            spot(p, unit * 1.1f, .18f * out)
            spot(Glint.pointAt(w, h, radiusPx, s + length / 2f), unit * .4f, .40f * out)
        }
        Glint.RIM -> for (j in 0 until 14) {
            val p = Glint.pointAt(w, h, radiusPx, start + dir * (length * t - j * unit * .13f))
            spot(p, unit * .22f, .55f * out * (1f - j / 14f))
        }
        Glint.STREAK -> {
            val cx = if (dir > 0) -w * .3f + w * 1.6f * t else w * 1.3f - w * 1.6f * t
            drawRect(Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = .45f * out), Color.Transparent),
                start = Offset(cx - w * .18f, 0f), end = Offset(cx + w * .18f, h)), blendMode = BlendMode.Plus)
        }
    }
}
