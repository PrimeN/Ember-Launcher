package app.ember.tv.ui

import app.ember.tv.data.toHex
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState

/** A focused action can be visible while the non-focusable title is still above the viewport. */
internal fun shouldRevealDetailsHeader(headerHeight: Int, viewportHeight: Int, topPadding: Int,
    actionsFocused: Boolean, headingFocused: Boolean, scrolled: Boolean): Boolean =
    scrolled && (headingFocused || (actionsFocused && headerHeight > 0 && headerHeight + topPadding <= viewportHeight))

/**
 * Keep a visible hero button in place instead of moving it to the TV focus pivot. [margin] (px) keeps
 * a focused item that far from the edges, so its focus zoom is not cut off by the list.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class DetailsBringIntoViewSpec(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val m = margin.coerceAtMost(((containerSize - size) / 2).coerceAtLeast(0f))
        return when {
            offset >= m && offset + size <= containerSize - m -> 0f
            size >= containerSize && offset <= 0 && offset + size >= containerSize -> 0f
            size >= containerSize && offset > 0 -> offset
            offset < m -> offset - m
            offset + size > containerSize - m -> offset + size - containerSize + m
            else -> 0f
        }
    }
}

/** The vertical page uses the same focus animation for whole-section and ordinary moves. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal class DetailsPageScrollSpec(
    private val state: LazyListState,
    private val normal: DetailsBringIntoViewSpec,
    private val fullHero: Boolean,
    private val actionsFocused: () -> Boolean,
    private val headingFocused: () -> Boolean,
    private val sourcesFocused: () -> Boolean,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val distance = normal.calculateScrollDistance(offset, size, containerSize)
        val layout = state.layoutInfo
        val items = layout.visibleItemsInfo
        if (sourcesFocused()) {
            return items.firstOrNull { it.key == "sourcesHeader" }?.offset?.toFloat() ?: distance
        }
        val header = items.firstOrNull { it.key == "header" } ?: return distance
        val headerFocused = actionsFocused() || headingFocused()
        if (headerFocused) {
            val reveal = shouldRevealDetailsHeader(header.size, containerSize.toInt(), layout.beforeContentPadding,
                actionsFocused(), headingFocused(), scrolled = true)
            return if (reveal) header.offset.toFloat() else distance
        }
        if (!fullHero || header.offset + header.size <= layout.viewportStartOffset) return distance
        val content = items.firstOrNull { it.key == "glassTitle" }?.offset
            ?: (header.offset + header.size + layout.mainAxisItemSpacing)
        return maxOf(content.toFloat(), distance)
    }
}

internal val DetailsBringIntoView = DetailsBringIntoViewSpec(0f)

/** Sorting in-flight results must not move remote focus to a different source at the same index. */
internal fun sourceRowKeys(sources: List<app.ember.tv.data.StreamOption>): List<String> {
    val counts = mutableMapOf<String, Int>()
    return sources.map { source ->
        val identity = kotlinx.serialization.json.JsonArray(listOf(source.addonName, source.url,
            source.infoHash, source.fileIdx?.toString(), source.serverRef, source.name, source.title)
            .map { it?.let { value -> kotlinx.serialization.json.JsonPrimitive(value) } ?: kotlinx.serialization.json.JsonNull }).toString()
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
            .toHex()
        val occurrence = counts[hash] ?: 0
        counts[hash] = occurrence + 1
        "$hash:$occurrence"
    }
}
