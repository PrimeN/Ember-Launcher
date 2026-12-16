package app.ember.tv.ui

import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.LayoutDirection

/** Manual scrolling must not leave a pinned, invisible hero button owning remote focus. */
@Composable
internal fun ReleaseHiddenHeroFocus(state: LazyListState, heroFocused: Boolean) {
    val manager = LocalFocusManager.current
    val focused by rememberUpdatedState(heroFocused)
    val visible by remember(state) { derivedStateOf {
        val layout = state.layoutInfo
        layout.visibleItemsInfo.any {
            it.key == "hero" && it.offset + it.size > layout.viewportStartOffset && it.offset < layout.viewportEndOffset
        }
    } }
    // Key on visibility alone: requesting an offscreen hero while moving Up must still restore it.
    LaunchedEffect(visible) { if (!visible && focused) manager.clearFocus() }
}

/** Vertical focus scrolling for the Home list; nested rows keep their normal horizontal policy. */
internal class HomeBringIntoViewSpec(
    private val state: LazyListState,
    private val normal: BringIntoViewSpec,
    private val heroFocused: () -> Boolean,
    private val heroFits: () -> Boolean,
    private val heroIndex: Int,
    private val focusedCarousel: () -> String? = { null },
    /** #699: with the details panel showing, the focused row's cards sit this far from the top. */
    private val panelInset: () -> Float = { 0f },
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val distance = normal.calculateScrollDistance(offset, size, containerSize)
        val layout = state.layoutInfo
        val fullRow = if (heroFocused()) {
            if (!heroFits()) return distance
            "hero"
        } else focusedCarousel()
        // Use the row bounds to align a full banner, even when its focused button is far below its top.
        if (fullRow != null) return layout.visibleItemsInfo.firstOrNull { it.key == fullRow }?.offset?.toFloat() ?: distance
        val inset = panelInset()
        if (inset > 0f) return offset - inset.coerceAtMost((containerSize - size).coerceAtLeast(0f))
        if (heroIndex < 0) return distance
        val firstContent = layout.visibleItemsInfo.firstOrNull { it.index == heroIndex + 1 } ?: return distance
        val top = (firstContent.offset - layout.viewportStartOffset).toFloat()
        // Keep the same boundary after the hero leaves visibleItemsInfo. Falling back to the
        // TV pivot at that point pulls the hero back in and repeatedly reverses the scroll.
        return if (offset >= top - 1f) maxOf(distance, top) else distance
    }
}

/** Align the focused card with the row's leading padding in either layout direction. */
internal class HomeMediaRowBringIntoViewSpec(
    private val state: LazyListState,
    private val direction: LayoutDirection,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val remaining = (containerSize - size).coerceAtLeast(0f)
        val inset = state.layoutInfo.beforeContentPadding.toFloat().coerceAtMost(remaining)
        return offset - if (direction == LayoutDirection.Rtl) remaining - inset else inset
    }
}

/** Let taps and reversals through. Hold same-direction repeats while the focused card is still arriving. */
internal class HomeRowRepeatGate {
    private var lastDirection = 0

    internal fun drop(direction: Int, repeated: Boolean, waitingForCard: Boolean): Boolean {
        val drop = repeated && waitingForCard && lastDirection == direction
        if (!drop) lastDirection = direction
        return drop
    }

    fun modifier(state: LazyListState, focusedKey: () -> Any?): Modifier = Modifier.onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.action != android.view.KeyEvent.ACTION_DOWN ||
            (key.keyCode != android.view.KeyEvent.KEYCODE_DPAD_LEFT && key.keyCode != android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
        ) return@onPreviewKeyEvent false

        val selected = focusedKey()
        val waitingForCard = state.isScrollInProgress && selected != null && state.layoutInfo.let { layout ->
            layout.visibleItemsInfo.none {
                it.key == selected && it.offset >= layout.viewportStartOffset &&
                    it.offset + it.size <= layout.viewportEndOffset
            }
        }
        drop(key.keyCode, key.repeatCount > 0, waitingForCard)
    }
}
