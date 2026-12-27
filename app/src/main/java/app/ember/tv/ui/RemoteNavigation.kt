package app.ember.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * #931: Back works in steps. The focused row first returns to its start, then the page to its top,
 * then focus goes up to the page's tab; only after that does Back leave the page.
 */
internal object BackSteps {
    private var rowOwner: Any? = null
    private var rowStep: (() -> Boolean)? = null
    /** The page's own steps (to the top, then to its tab); set by the page area. */
    var page: (() -> Boolean)? = null

    fun row(owner: Any, step: () -> Boolean) { rowOwner = owner; rowStep = step }
    fun clearRow(owner: Any) { if (rowOwner === owner) { rowOwner = null; rowStep = null } }

    /** Takes one step if there is one left; false when Back should do what it always did. */
    fun take(): Boolean =
        runCatching { rowStep?.invoke() == true }.getOrDefault(false) ||
            runCatching { page?.invoke() == true }.getOrDefault(false)

    internal fun reset() { rowOwner = null; rowStep = null; page = null }
}

/**
 * #931: an arrow that can't move focus (the last card in a row, the top of a page) gives the focused
 * item a small nudge that way, so the press doesn't seem lost.
 */
internal object EdgeNudge {
    /** The nudge in dp, read only by the focused item while it draws. */
    val x = mutableFloatStateOf(0f)
    val y = mutableFloatStateOf(0f)
    const val DISTANCE_DP = 8f
    const val DURATION_MS = 220

    suspend fun play(dx: Int, dy: Int) {
        val shake = Animatable(0f)
        shake.animateTo(0f, keyframes {
            durationMillis = DURATION_MS
            DISTANCE_DP at DURATION_MS / 4
            -DISTANCE_DP / 3 at DURATION_MS * 3 / 5
            0f at DURATION_MS
        }) { x.floatValue = value * dx; y.floatValue = value * dy }
        x.floatValue = 0f; y.floatValue = 0f
    }
}

/** #931: moves the focused item by the current edge nudge; unfocused items don't follow it. */
internal fun Modifier.edgeNudge(focused: () -> Boolean): Modifier = graphicsLayer {
    if (focused()) {
        translationX = EdgeNudge.x.floatValue * density
        translationY = EdgeNudge.y.floatValue * density
    }
}
