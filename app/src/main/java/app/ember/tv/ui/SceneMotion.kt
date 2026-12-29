package app.ember.tv.ui

import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.getValue

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/** #902: the most a page entrance moves on in one frame, however long that frame took. */
private const val ENTRANCE_MAX_STEP_MS = 34L
internal val PanelEaseOut = CubicBezierEasing(.12f, 1f, .4f, 1f)
/** A soft start and a long, gentle landing: the navbar's colours and the page entrance. */
internal val SoftEase = CubicBezierEasing(.2f, .1f, 0f, 1f)

/**
 * A page opened from the navbar slides in from a tenth of the screen's width in the direction of
 * travel while it fades in.
 */
@Composable internal fun Modifier.pageEnter(scene: Any?, direction: Int = 0): Modifier {
    val slide = PolishMotion.duration(TvTokens.Motion.PageSlide, LocalRenderOptions.current, LocalReduceMotion.current)
    if (slide == 0) return this
    val travel = remember(scene) { direction }
    // #902: the entrance keeps its own clock, which moves at most two frames' worth per frame. A page
    // whose first frames are slow to build then still slides and fades in fully, instead of the time
    // spent building using up the animation so the page jumps into place.
    val elapsed = remember(scene) { mutableFloatStateOf(0f) }
    LaunchedEffect(scene) {
        var last = -1L
        while (elapsed.floatValue < slide) {
            withFrameMillis { now ->
                if (last >= 0) elapsed.floatValue = (elapsed.floatValue + (now - last).coerceIn(0L, ENTRANCE_MAX_STEP_MS)).coerceAtMost(slide.toFloat())
                last = now
            }
        }
    }
    return graphicsLayer {
        val t = elapsed.floatValue
        val move = SoftEase.transform((t / slide).coerceIn(0f, 1f))
        // #879: visible from the first frame and fully in well before the slide ends, so a page never looks slow to arrive.
        val fade = SoftEase.transform((t / (slide * 5f / 8f)).coerceIn(0f, 1f))
        alpha = .35f + .65f * fade
        translationX = travel * size.width * .1f * (1f - move)
    }
}

@Composable
internal fun rememberEntranceProgress(identity: Any?, duration: Int): State<Float> {
    if (duration == 0) return rememberUpdatedState(1f)
    return key(identity) {
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        animateFloatAsState(if (entered) 1f else 0f, tween(duration, easing = PanelEaseOut), label = "entrance")
    }
}

/** Draw the incoming scene over its stable backdrop and let focus register immediately. */
@Composable internal fun Modifier.sceneEnter(scene:Any?, panel:Boolean=false, direction: Int = 0):Modifier {
    val duration = PolishMotion.duration(if (panel) TvTokens.Motion.Panel else TvTokens.Motion.Page,
        LocalRenderOptions.current, LocalReduceMotion.current)
    if (duration == 0) return this
    // Capture direction for the lifetime of this entrance, including when focus returns from a tab.
    val travel = remember(scene) { direction }
    val progress = rememberEntranceProgress(scene, duration)
    return graphicsLayer {
        alpha = .82f + .18f * progress.value
        translationX = travel * 16.dp.toPx() * (1f - progress.value)
    }
}

@Composable
internal fun EdgePanelMotion(dim: Float, progress: State<Float>) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val motion = PolishMotion.duration(TvTokens.Motion.EdgePanel, LocalRenderOptions.current, LocalReduceMotion.current) > 0
    DisposableEffect(window, motion) {
        window?.setWindowAnimations(if (motion) app.ember.tv.R.style.EmberEdgePanelMotion else 0)
        onDispose { }
    }
    DialogBackdrop(window, dim, progress)
}

/**
 * Let Android own dialog enter/exit lifetimes; Compose never keeps an outgoing focus tree.
 * With live glass (High image quality, Frosted glass on) the system also blurs what is behind the
 * popup, on Android 12+ TVs that allow cross-window blur; it turns off again if the TV stops
 * allowing it (for example while a tunnelled video plays or in battery saving).
 */
@Composable internal fun DialogMotion(dimAmount: Float = FloatingPanelStyle.scrim.alpha) {
    val enabled=PolishMotion.duration(TvTokens.Motion.Panel,LocalRenderOptions.current,LocalReduceMotion.current)>0
    val window=(LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window,enabled) {
        window?.setWindowAnimations(if(enabled)app.ember.tv.R.style.EmberPanelMotion else 0)
        onDispose { }
    }
    DialogBackdrop(window, dimAmount)
}

/**
 * #891: a page kept built while another is shown. It isn't placed or drawn, so it takes no focus.
 * #902: it stays measured at full size, so its rows stay laid out with their cards built, and opening
 * it again only has to draw it.
 */
/**
 * #931: a page kept ready behind the one showing takes no focus. Anything on it that asks for focus
 * (restoring a remembered card when its data refreshes, say) is refused, so focus can't move into a
 * page that isn't on screen. Once the page shows again it takes focus as usual.
 */
@androidx.compose.runtime.Composable
internal fun Modifier.pageFocusFence(active: Boolean, focusShown: () -> Unit): Modifier {
    val showing by androidx.compose.runtime.rememberUpdatedState(active)
    var holds by remember { mutableStateOf(false) }
    // A page hidden while it still held focus (left by the Home button, say) hands it to the page shown.
    LaunchedEffect(active) { if (!active) { withFrameNanos { }; if (holds) runCatching(focusShown) } }
    return this.then(Modifier.focusProperties { onEnter = { if (!showing) cancelFocusChange() } }
        .onFocusChanged { holds = it.hasFocus }.focusGroup())
}

/**
 * #945: one of the pages kept ready (#891), in its own drawing layer whether it shows or not, so the
 * layer and what it has drawn are kept from one visit to the next. Hidden pages are not placed, so
 * nothing on them can be focused or drawn. While focus rests on a hidden page's tab ([warm]), the page
 * is placed and drawn fully transparent, so its drawing is ready by the time it opens and opening it
 * only makes it opaque, as the system launcher's pager makes the next page visible before it slides in.
 */
@Composable
internal fun Modifier.keptPage(active: Boolean, warm: Boolean): Modifier {
    val shown by rememberUpdatedState(active)
    val placed by rememberUpdatedState(active || warm)
    return this.then(Modifier.layout { measurable, constraints ->
        val full = if (constraints.hasBoundedWidth && constraints.hasBoundedHeight)
            constraints.copy(minWidth = constraints.maxWidth, minHeight = constraints.maxHeight) else constraints
        val p = measurable.measure(full)
        if (!placed) layout(0, 0) {}
        else layout(p.width, p.height) { p.placeWithLayer(0, 0) { alpha = if (shown) 1f else 0f } }
    })
}

internal fun Modifier.parkedPage(): Modifier = this.then(Modifier.layout { measurable, constraints ->
    measurable.measure(constraints)
    layout(0, 0) {}
})
