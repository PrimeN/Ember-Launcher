package app.ember.tv.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.LayoutDirection
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** The Home modifier below handles relocation. The lazy list still owns drag and accessibility scrolling. */
internal val HomeFocusScrollHandled = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

internal object HomeScrollMotion {
    // A fifth-power ease-out whose length grows with the distance, (distance / screen + 1) x base,
    // capped at two seconds. The bases are set to the glide measured on its Home: about 450 ms for one row.
    const val VERTICAL_BASE_MS = 340
    const val HORIZONTAL_BASE_MS = 250
    const val FAST_HORIZONTAL_BASE_MS = 180
    const val MAX_MS = 2_000
    // Follow normal display intervals, but limit the jump after an exceptional main-thread stall.
    const val MAX_FRAME_NANOS = 50_000_000L
    /** A follow-up request for the row that just arrived, this soon and this small, is a re-measure, not a move. */
    const val SETTLE_MS = 400L
    const val SETTLE_PX = 64f
    val easing = Easing { fraction -> val r = fraction - 1f; r * r * r * r * r + 1f }

    fun duration(distance: Float, viewport: Int, base: Int): Int =
        ((abs(distance) / viewport.coerceAtLeast(1) + 1f) * base).toInt().coerceAtMost(MAX_MS)

    fun frameStep(previous: Long, current: Long): Long =
        if (previous < 0L) 0L else (current - previous).coerceIn(0L, MAX_FRAME_NANOS)

    fun retargetDuration(distance: Float, previousDistance: Float, previousMs: Int, limitMs: Int): Int {
        val fraction = (abs(distance) / abs(previousDistance).coerceAtLeast(1f)).coerceAtMost(1f)
        val correction = (fraction * previousMs).toInt().coerceAtLeast(80)
        return if (fraction < 1f) minOf(correction, limitMs) else limitMs
    }
}

internal fun Modifier.homeFocusScroll(
    state: LazyListState,
    alignment: BringIntoViewSpec,
    vertical: Boolean,
    reducedMotion: Boolean,
    direction: LayoutDirection = LayoutDirection.Ltr,
): Modifier = then(HomeFocusScrollElement(state, alignment, vertical, reducedMotion, direction))

private data class HomeFocusScrollElement(
    val state: LazyListState,
    val alignment: BringIntoViewSpec,
    val vertical: Boolean,
    val reducedMotion: Boolean,
    val direction: LayoutDirection,
) : ModifierNodeElement<HomeFocusScrollNode>() {
    override fun create() = HomeFocusScrollNode(this)
    override fun update(node: HomeFocusScrollNode) { node.options = this }
}

/**
 * #860: whether Home's rows are gliding. Work that only decorates the page (the
 * backdrop's colour or artwork) waits for the move to finish instead of running on its frames.
 */
internal object MotionActivity {
    private val active = androidx.compose.runtime.mutableIntStateOf(0)
    val moving: Boolean get() = active.intValue > 0
    fun started() { active.intValue++ }
    fun stopped() { active.intValue = (active.intValue - 1).coerceAtLeast(0) }
}

private class HomeFocusScrollNode(var options: HomeFocusScrollElement) : Modifier.Node(), BringIntoViewModifierNode {
    private data class RowAnchor(val key: Any, val offset: Float)

    private class Scroll(
        val state: LazyListState,
        var anchor: RowAnchor?,
        var target: Float,
        var duration: Int,
    ) {
        var position = 0f
    }

    private var activeScroll: Scroll? = null
    private var scrollJob: Job? = null
    private var settledKey: Any? = null
    private var settledAt = 0L

    override fun onDetach() {
        activeScroll = null
        scrollJob?.cancel()
        scrollJob = null
    }

    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        // Focus requests relocation before observers have reported which row or hero owns focus.
        yield()
        if (!isAttached || !childCoordinates.isAttached) return
        val layout = requireLayoutCoordinates()
        val bounds = boundsProvider() ?: return
        val rect = bounds.translate(layout.localBoundingBoxOf(childCoordinates, clipBounds = false).topLeft)
        val (state, alignment, vertical, reducedMotion, direction) = options
        val offset = if (vertical) rect.top else rect.left
        val size = if (vertical) rect.height else rect.width
        val viewport = if (vertical) layout.size.height else layout.size.width
        if (viewport <= 0) return
        val distance = alignment.calculateScrollDistance(offset, size, viewport.toFloat())
        val delta = if (!vertical && direction == LayoutDirection.Rtl) -distance else distance
        val baseDuration = when {
            vertical -> HomeScrollMotion.VERTICAL_BASE_MS
            RepeatThrottle.fastSideways -> HomeScrollMotion.FAST_HORIZONTAL_BASE_MS
            else -> HomeScrollMotion.HORIZONTAL_BASE_MS
        }
        val anchor = if (vertical) rowAnchor(state, offset) else null
        val now = android.os.SystemClock.uptimeMillis()
        if (activeScroll == null && anchor != null && anchor.key == settledKey && now - settledAt < HomeScrollMotion.SETTLE_MS &&
            abs(delta) < HomeScrollMotion.SETTLE_PX) {
            if (ScrollTiming.recording.value) ScrollTiming.event("  Home follow-up of ${delta.toInt()} px skipped")
            return
        }
        if (ScrollTiming.recording.value && abs(delta) >= 0.5f)
            ScrollTiming.event("  ${if (vertical) "Home vertical" else "Home horizontal"} scroll ${delta.toInt()} px${if (activeScroll != null) " (retarget)" else ""}")

        coroutineScope {
            // The parent can align the same card on its own axis while this list is moving.
            launch {
                bringIntoView {
                    val current = boundsProvider() ?: return@bringIntoView rect
                    if (!layout.isAttached || !childCoordinates.isAttached) return@bringIntoView rect
                    current.translate(layout.localBoundingBoxOf(childCoordinates, clipBounds = false).topLeft)
                }
            }
            if (reducedMotion) {
                scrollJob?.cancel()
                activeScroll = null
                if (abs(delta) >= 0.5f) state.scrollBy(delta)
            } else updateScroll(state, anchor, delta, viewport, baseDuration)?.join()
        }
    }

    private fun rowAnchor(state: LazyListState, offset: Float): RowAnchor? {
        val layout = state.layoutInfo
        val position = offset + layout.viewportStartOffset
        val row = layout.visibleItemsInfo.firstOrNull { position >= it.offset && position < it.offset + it.size }
        return row?.let { RowAnchor(it.key, position - it.offset) }
    }

    private fun updateScroll(
        state: LazyListState,
        anchor: RowAnchor?,
        delta: Float,
        viewport: Int,
        baseDuration: Int,
    ): Job? {
        val current = activeScroll
        if (current != null && current.state === state) {
            val previous = current.anchor
            // Lazy lists forward child bounds in viewport coordinates. The row key and the
            // focused card's offset within it stay stable as that viewport moves.
            if (anchor == null || previous?.key != anchor.key || abs(previous.offset - anchor.offset) >= 0.5f) {
                current.anchor = anchor
                val target = current.position + delta
                if (abs(target - current.target) >= 0.5f) {
                    current.target = target
                    current.duration = HomeScrollMotion.duration(delta, viewport, baseDuration)
                }
            }
            return scrollJob
        }
        scrollJob?.cancel()
        activeScroll = null
        if (abs(delta) < 0.5f) return null

        val scroll = Scroll(state, anchor, delta, HomeScrollMotion.duration(delta, viewport, baseDuration))
        activeScroll = scroll
        scrollJob = coroutineScope.launch {
            MotionActivity.started()
            try {
                state.scroll {
                    val durationScale = coroutineContext[MotionDurationScale]
                    var animation = scrollAnimation(scroll.position, scroll.target, scroll.duration, HomeScrollMotion.easing)
                    var frame = -1L
                    var playTime = 0L
                    while (true) {
                        // Anchor the tween to the first vsync. Focus feedback is independent of relocation.
                        val nextFrame = withFrameNanos { it }
                        if (animation.targetValue != scroll.target) {
                            val distance = scroll.target - scroll.position
                            if (abs(distance) < 0.5f) break
                            val velocity = animation.getVelocityVectorFromNanos(playTime).value
                            val correctionMs = HomeScrollMotion.retargetDuration(distance,
                                animation.targetValue - animation.initialValue,
                                (animation.durationNanos / 1_000_000L).toInt(), scroll.duration)
                            animation = scrollAnimation(scroll.position, scroll.target, correctionMs,
                                retargetEasing(distance, velocity, correctionMs))
                            playTime = 0L
                        }
                        val scale = durationScale?.scaleFactor ?: 1f
                        val elapsed = HomeScrollMotion.frameStep(frame, nextFrame)
                        playTime = if (scale > 0f) playTime + (elapsed / scale).toLong()
                            else animation.durationNanos
                        frame = nextFrame
                        val step = animation.getValueFromNanos(playTime) - scroll.position
                        scroll.position += scrollBy(step)
                        if (animation.isFinishedFromNanos(playTime) ||
                            (step > 0f && !state.canScrollForward) || (step < 0f && !state.canScrollBackward)) break
                    }
                }
            } finally {
                MotionActivity.stopped()
                if (activeScroll === scroll) {
                    activeScroll = null
                    settledKey = scroll.anchor?.key
                    settledAt = android.os.SystemClock.uptimeMillis()
                }
            }
        }
        return scrollJob
    }

    private fun scrollAnimation(from: Float, to: Float, duration: Int, easing: Easing) =
        TargetBasedAnimation(tween(duration, easing = easing), Float.VectorConverter, from, to)

    private fun retargetEasing(distance: Float, velocity: Float, duration: Int): Easing {
        // Match the outgoing velocity when continuing in the same direction. Bound the
        // starting slope for a short correction, and ease into a reversal without overshoot.
        val slope = (velocity * (duration / 1000f) / distance).coerceIn(0f, 3f)
        return Easing { fraction ->
            val remaining = 1f - fraction
            fraction * fraction * (3f - 2f * fraction) + slope * fraction * remaining * remaining
        }
    }
}

/** A banner enters as a unit even when the lazy list has only placed it for focus search. */
internal fun Modifier.homeFocusAnchor(enabled: Boolean = true): Modifier =
    if (enabled) then(HomeFocusAnchorElement) else this

private data object HomeFocusAnchorElement : ModifierNodeElement<HomeFocusAnchorNode>() {
    override fun create() = HomeFocusAnchorNode()
    override fun update(node: HomeFocusAnchorNode) = Unit
}

private class HomeFocusAnchorNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        bringIntoView()
    }
}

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
    /** #899: with the top bar drawn over Home, rows past the hero stop this far below the top edge. */
    private val topMargin: () -> Float = { 0f },
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val distance = normal.calculateScrollDistance(offset, size, containerSize)
        val layout = state.layoutInfo
        val fullRow = if (heroFocused()) {
            if (!heroFits()) return distance
            "hero"
        } else focusedCarousel()
        // Use the row bounds to align a full banner, even when its focused button is far below its top.
        if (fullRow != null) {
            return layout.visibleItemsInfo.firstOrNull { it.key == fullRow }?.offset?.toFloat()
                ?: (offset - layout.beforeContentPadding)
        }
        val inset = panelInset()
        if (inset > 0f) return offset - inset.coerceAtMost((containerSize - size).coerceAtLeast(0f))
        if (heroIndex < 0) return distance
        val firstContent = layout.visibleItemsInfo.firstOrNull { it.index == heroIndex + 1 }
        // A focus search can place the destination beyond the reported viewport. When only the
        // hero is visible, its trailing edge is enough to keep it out of the destination frame.
        val top = firstContent?.offset ?: layout.visibleItemsInfo.firstOrNull { it.key == "hero" }?.let { it.offset + it.size }
            ?: return distance
        val boundary = (top - layout.viewportStartOffset).toFloat() - topMargin()
        return if (offset >= boundary - 1f) maxOf(distance, boundary) else distance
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

/** A held arrow waits until the selection it just moved to is on screen. */
internal fun LazyListState.waitingForFocusedCard(key: Any?): Boolean =
    key != null && isScrollInProgress && layoutInfo.let { layout ->
        layout.visibleItemsInfo.none {
            it.key == key && it.offset >= layout.viewportStartOffset &&
                it.offset + it.size <= layout.viewportEndOffset
        }
    }
