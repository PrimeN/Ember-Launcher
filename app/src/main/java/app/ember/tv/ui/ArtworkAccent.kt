package app.ember.tv.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** #695: the title's colour while its media page is open; null when the setting is off or the picture has no clear colour. */
internal val LocalArtworkAccent = staticCompositionLocalOf<Color?> { null }

/** #695: hands the media page's colour to the player, which opens from it. Cleared when the page closes. */
internal object ArtworkAccentHolder {
    @Volatile var color: Int? = null
}

/**
 * #695: an accent from a picture's main colour. Greys, near-blacks and washed-out colours give null (your accent
 * stays); dark colours are brightened and dull ones given a little more colour so they read on a dark page.
 */
internal fun artworkAccent(color: Color?): Color? {
    if (color == null || color == Color.Unspecified) return null
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    if (hsv[1] < .28f || hsv[2] < .12f) return null
    hsv[1] = hsv[1].coerceIn(.45f, .85f)
    hsv[2] = hsv[2].coerceAtLeast(.85f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
