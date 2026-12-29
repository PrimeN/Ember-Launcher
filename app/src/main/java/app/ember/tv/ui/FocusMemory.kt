package app.ember.tv.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onPlaced

/** A title can occur in several rows: identity alone is not a return address. */
internal data class CardOrigin(
    val profile: String,
    val scene: String?,
    val slot: Int,
    val item: String,
    val row: String? = null,
) {
    fun sameCard(other: CardOrigin): Boolean =
        profile == other.profile && scene == other.scene && item == other.item &&
            if (row == null) other.row == null && slot == other.slot else row == other.row
}
internal class FocusReturnState {
    var focused: CardOrigin? = null
    var target by mutableStateOf<CardOrigin?>(null)
        private set
    var item by mutableStateOf<String?>(null)
        private set
    var returning by mutableStateOf(false)
        private set

    fun open(id: String) {
        returning = false
        item = id
        target = focused?.takeIf { it.item == id }
    }

    fun beginReturn() { returning = item != null }
    fun matches(origin: CardOrigin) = target?.sameCard(origin) == true
    fun returningTo(profile: String, scene: String?): CardOrigin? =
        target?.takeIf { returning && it.profile == profile && it.scene == scene }

    fun clear() {
        returning = false
        item = null
        target = null
    }
}

val LocalFocusProfile = staticCompositionLocalOf { "default" }
object FocusMemory {
    internal val state = FocusReturnState()
    var pending: String?
        get() = state.item
        set(value) { if (value == null) state.clear() else state.open(value) }
}

/**
 * The card being returned to, read so that only the reader whose answer changes is rebuilt when a
 * return starts or ends. [row]: only a return to that row (null row: none); [anyRow]: any row.
 */
@Composable
internal fun rememberReturning(row: String?, anyRow: Boolean = false): CardOrigin? {
    val profile = LocalFocusProfile.current
    val scene = LocalFocusScene.current
    return remember(profile, scene, row, anyRow) {
        derivedStateOf {
            FocusMemory.state.returningTo(profile, scene)?.takeIf { anyRow || (row != null && it.row == row) }
        }
    }.value
}

/** The slot includes the keyed row/card, and stays stable across details visits. */
@Composable
fun Modifier.restoreFocus(id: String, row: String? = LocalCardRow.current): Modifier {
    val requester = remember { FocusRequester() }
    @Suppress("DEPRECATION")
    val origin = CardOrigin(LocalFocusProfile.current, LocalFocusScene.current, currentCompositeKeyHash, id, row)
    var placed by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    // #947: read where it's used, so a page opening doesn't rebuild every card on it.
    val interactive = LocalSceneInteractiveState.current
    SideEffect { if (focused && interactive.value) FocusMemory.state.focused = origin }
    // The page this card is on opening while it holds focus.
    if (focused) LaunchedEffect(origin, interactive) {
        androidx.compose.runtime.snapshotFlow { interactive.value }.collect { if (it && focused) FocusMemory.state.focused = origin }
    }
    val canReturn by remember(origin, interactive) {
        derivedStateOf { interactive.value && FocusMemory.state.returning && FocusMemory.state.matches(origin) }
    }
    LaunchedEffect(origin, placed, canReturn) {
        if (!placed || !canReturn) return@LaunchedEffect
        repeat(2) {
            withFrameNanos { }
            if (!FocusMemory.state.returning || !FocusMemory.state.matches(origin)) return@LaunchedEffect
            if (runCatching { requester.requestFocus() }.getOrDefault(false)) {
                FocusMemory.pending = null
                return@LaunchedEffect
            }
        }
    }
    return focusRequester(requester).onPlaced { placed = true }
        .onFocusChanged {
            focused = it.isFocused
            if (focused && interactive.value) FocusMemory.state.focused = origin
        }
}
