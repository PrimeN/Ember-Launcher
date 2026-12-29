package app.ember.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.launch
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.offset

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

    /** The nudge for an arrow key, in screen directions (the arrows move on screen, also right to left). */
    fun offset(keyCode: Int): Pair<Int, Int>? = when (keyCode) {
        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
        android.view.KeyEvent.KEYCODE_DPAD_UP -> 0 to -1
        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0 to 1
        else -> null
    }

    suspend fun play(dx: Int, dy: Int) {
        val shake = Animatable(0f)
        try {
            shake.animateTo(0f, keyframes {
                durationMillis = DURATION_MS
                DISTANCE_DP at DURATION_MS / 4
                -DISTANCE_DP / 3 at DURATION_MS * 3 / 5
                0f at DURATION_MS
            }) { x.floatValue = value * dx; y.floatValue = value * dy }
        } catch (e: IllegalStateException) {
            // #934: a nudge is only a hint; without a frame clock it is skipped, never a crash.
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            x.floatValue = 0f; y.floatValue = 0f
        }
    }
}

/** #931: moves the focused item by the current edge nudge; unfocused items don't follow it. */
internal fun Modifier.edgeNudge(focused: () -> Boolean): Modifier = this.then(Modifier.offset {
    // #943: moved where it is placed, with no drawing layer of its own; only the focused item reads the
    // nudge, so it doesn't touch the others while it plays.
    if (!focused()) androidx.compose.ui.unit.IntOffset.Zero
    else androidx.compose.ui.unit.IntOffset((EdgeNudge.x.floatValue * density).toInt(), (EdgeNudge.y.floatValue * density).toInt())
})

/** #931: whether the arrow being handled now is a held repeat; set for every arrow press. */
internal object HeldArrow {
    @Volatile var active = false

    fun onKey(event: android.view.KeyEvent) {
        if (event.action != android.view.KeyEvent.ACTION_DOWN) return
        when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
            android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> active = event.repeatCount > 0
        }
    }
}

/** #931: the focused item's options (what a long OK press opens), for the remote's Menu button. */
internal object FocusedOptions {
    private var owner: Any? = null
    private var action: (() -> Unit)? = null

    fun set(owner: Any, open: () -> Unit) { this.owner = owner; action = open }
    fun clear(owner: Any) { if (this.owner === owner) { this.owner = null; action = null } }

    /** Opens them; false when the focused item has none. */
    fun open(): Boolean = action?.let { runCatching(it); true } ?: false
}

/**
 * #931: a row's ends hold focus. Left on the first card or Right on the last stays put (the item
 * nudges) instead of jumping to the nearest card in another row. The start end still goes to the side
 * menu, on a new press only, when the menu sits at that edge.
 */
@androidx.compose.runtime.Composable
internal fun Modifier.rowEnds(): Modifier {
    val side = LocalSideNavigation.current
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val navigation = LocalNavigationFocus.current
    return this.then(Modifier.focusProperties {
        onExit = {
            val direction = requestedFocusDirection
            if (direction == androidx.compose.ui.focus.FocusDirection.Left || direction == androidx.compose.ui.focus.FocusDirection.Right) {
                val start = if (rtl) androidx.compose.ui.focus.FocusDirection.Right else androidx.compose.ui.focus.FocusDirection.Left
                val toMenu = side && direction == start && !HeldArrow.active && navigation?.requestActiveTab() == true
                if (!toMenu) cancelFocusChange()
            }
        }
    }.focusGroup())
}

/**
 * #931: arrows in a menu or dialog window, which doesn't pass through the activity: the move click
 * only when focus moved (softer while held), and a nudge when it couldn't.
 */
@androidx.compose.runtime.Composable
internal fun Modifier.windowRemote(): Modifier {
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return this.then(Modifier.onPreviewKeyEvent { e ->
        HeldArrow.onKey(e.nativeKeyEvent)
        if (arrowDirection(e.nativeKeyEvent.keyCode) == null) RemoteSounds.onKey(context, e.nativeKeyEvent)
        false
    }.onKeyEvent { e ->
        val direction = arrowDirection(e.nativeKeyEvent.keyCode) ?: return@onKeyEvent false
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
        val moved = focus.moveFocus(direction)
        RemoteSounds.onKey(context, e.nativeKeyEvent, moved)
        if (!moved && e.nativeKeyEvent.repeatCount == 0) EdgeNudge.offset(e.nativeKeyEvent.keyCode)?.let { (dx, dy) ->
            scope.launch { EdgeNudge.play(dx, dy) }
        }
        true
    })
}

private fun arrowDirection(keyCode: Int): androidx.compose.ui.focus.FocusDirection? = when (keyCode) {
    android.view.KeyEvent.KEYCODE_DPAD_UP -> androidx.compose.ui.focus.FocusDirection.Up
    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> androidx.compose.ui.focus.FocusDirection.Down
    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> androidx.compose.ui.focus.FocusDirection.Left
    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> androidx.compose.ui.focus.FocusDirection.Right
    else -> null
}
