package app.ember.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import app.ember.tv.data.mediaKey

/** A decoded image fades over the opaque base. A newer title can shorten the current handoff. */
@Composable
internal fun HeroPictureFade(
    target: ReadyArtwork,
    crossfade: Boolean,
    onPresented: ((ReadyArtwork) -> Unit)? = null,
    content: @Composable (ReadyArtwork) -> Unit,
) {
    ReadyPictureFade(target, crossfade, { it }, { it.transitionKey() }, onPresented = onPresented, content = content)
}

@Composable
internal fun <T : Any> ReadyPictureFade(
    target: T,
    crossfade: Boolean,
    artwork: (T) -> ReadyArtwork,
    identity: (T) -> Any?,
    onPresented: ((T) -> Unit)? = null,
    presentDominantLayer: Boolean = false,
    slideDirection: ((T, T) -> Int)? = null,
    content: @Composable (T) -> Unit,
) {
    val options = LocalRenderOptions.current
    if (artwork(target).drawable == null || !crossfade || options.lowPower || LocalReduceMotion.current || !options.animationsEnabled) {
        if (onPresented != null) SideEffect { onPresented(target) }
        content(target)
        return
    }

    val profile = LocalFocusProfile.current
    val cacheRevision by app.ember.tv.data.ArtworkCaches.revision.collectAsState()
    var base by remember(profile, cacheRevision) { mutableStateOf(target) }
    var incoming by remember(profile, cacheRevision) { mutableStateOf<T?>(null) }
    val blend = remember(profile, cacheRevision) { Animatable(1f) }
    val latest by rememberUpdatedState(target)
    val title = identity(target)
    val dominant by remember(blend) { derivedStateOf { blend.value >= .5f } }
    val showIncoming = !presentDominantLayer || dominant

    SideEffect {
        // A newer decode of the same title replaces its pixels at the current opacity.
        if (identity(base) == title && base != target) base = target
        if (incoming?.let(identity) == title && incoming != target) incoming = target
        onPresented?.invoke(if (showIncoming) incoming ?: base else base)
    }
    LaunchedEffect(profile, cacheRevision, title) {
        val previousIncoming = incoming
        if (previousIncoming != null) {
            // Finish quickly to free a layer, or fade back to the base when focus reverses.
            val returnsToBase = identity(base) == title
            blend.animateTo(if (returnsToBase) 0f else 1f, tween(HeroFadeTiming.INTERRUPTED_MS))
            if (!returnsToBase) base = incoming ?: previousIncoming
            incoming = null
        }
        if (identity(base) == title) return@LaunchedEffect

        blend.snapTo(0f)
        incoming = latest
        val duration = if (slideDirection == null) HeroFadeTiming.duration(artwork(latest).loadElapsedMs) else 280
        blend.animateTo(1f, tween(duration, easing = HeroFadeTiming.Easing))
        base = incoming ?: latest
        incoming = null
    }

    Box(Modifier.fillMaxSize()) {
        val overlay = incoming
        val direction = if (overlay == null) 0 else slideDirection?.invoke(base, overlay) ?: 0
        for (picture in listOfNotNull(base, overlay)) key(identity(picture)) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                this.alpha = if (picture === overlay) blend.value else 1f
                if (picture === overlay && direction != 0) {
                    translationX = direction * size.width * .08f * (1f - blend.value)
                }
            }) { content(picture) }
        }
    }
}

private fun ReadyArtwork.transitionKey(): Any? = meta?.mediaKey() ?: source ?: drawable

internal object HeroFadeTiming {
    private const val FULL_MS = 750
    private const val MIN_MS = 200
    const val INTERRUPTED_MS = 80
    val Easing = CubicBezierEasing(0.2f, 0.1f, 0f, 1f)

    fun duration(loadElapsedMs: Long): Int =
        (FULL_MS - loadElapsedMs.coerceIn(0L, (FULL_MS - MIN_MS).toLong())).toInt()
}
