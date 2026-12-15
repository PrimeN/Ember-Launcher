package app.ember.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * #606: the hero picture changes with a fade instead of jumping. With full animations the old and
 * new pictures cross-fade. With a constrained budget and animations enabled, the old
 * one fades out and the new one fades in, so only one full-screen picture is drawn at a time.
 */
@Composable
internal fun <T> HeroPictureFade(target: T, crossfade: Boolean, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit) {
    if (LocalReduceMotion.current || !LocalRenderOptions.current.animationsEnabled) {
        content(target)
        return
    }
    if (crossfade) {
        // Keyed on the picture, so a new crop or position of the same picture doesn't fade.
        val latest by androidx.compose.runtime.rememberUpdatedState(target)
        Crossfade(key(target), animationSpec = tween(HeroFadeTiming.CROSSFADE_MS, easing = FastOutSlowInEasing), label = "hero picture") { k ->
            val forKey = remember(k) { target }
            content(if (key(latest) == k) latest else forKey)
        }
        return
    }
    var shown by remember { mutableStateOf(target) }
    val alpha = remember { Animatable(1f) }
    val newKey = key(target)
    // The same picture (a new crop or position): shown at once.
    androidx.compose.runtime.SideEffect { if (key(shown) == newKey && shown != target) shown = target }
    LaunchedEffect(newKey) {
        if (key(shown) == newKey) { alpha.snapTo(1f); return@LaunchedEffect }
        alpha.animateTo(0f, tween(HeroFadeTiming.OUT_MS))
        shown = target
        alpha.animateTo(1f, tween(HeroFadeTiming.IN_MS))
    }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { content(shown) }
}

internal object HeroFadeTiming {
    const val CROSSFADE_MS = 650
    const val OUT_MS = 200
    const val IN_MS = 320
}
