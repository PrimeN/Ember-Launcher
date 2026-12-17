package app.ember.tv.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

enum class CollectionMediaKind { IMAGE, VIDEO }

/** Motion is opt-in and belongs only to the currently focused, foreground collection. */
object CollectionMotion {
    fun allowed(enabled: Boolean, focused: Boolean, active: Boolean, reduced: Boolean, kids: Boolean = false) =
        enabled && focused && active && !reduced && !kids
    fun remote(url: String?) = url?.toHttpUrlOrNull() != null
    // #901: tiles ask this several times each time they draw; a link is parsed once.
    private val kinds = android.util.LruCache<String, Any>(256)
    private val NONE = Any()
    fun knownKind(url: String?): CollectionMediaKind? {
        if (url == null) return null
        val known = kinds.get(url) ?: (parseKind(url) ?: NONE).also { kinds.put(url, it) }
        return known as? CollectionMediaKind
    }
    private fun parseKind(url: String): CollectionMediaKind? = when (url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)) {
        "mp4", "m4v", "webm", "mkv", "mov", "m3u8", "mpd", "ts" -> CollectionMediaKind.VIDEO
        "gif", "webp", "apng", "png", "jpg", "jpeg", "avif" -> CollectionMediaKind.IMAGE
        else -> null
    }
    fun kind(url: String?, videoHint: Boolean) = knownKind(url) ?: if (videoHint) CollectionMediaKind.VIDEO else CollectionMediaKind.IMAGE
    fun imageBound(lowPower: Boolean) = if (lowPower) 512 else 960
    /** #543: covers on tiles, which are never wider than about 600 pixels even when focused. */
    fun tileBound(lowPower: Boolean) = if (lowPower) 384 else 640
    fun imageCacheKey(animate: Boolean, lowPower: Boolean) = "${if (animate) "motion" else "still"}:${imageBound(lowPower)}"
    fun nextAttempt(url: String, attempt: Int) = if (knownKind(url) == null && attempt == 0) 1 else 2
}

/** A stale tile's disposal must never release the newer tile's preview decoder. Main-thread owner. */
internal class ExclusiveCollectionPreview<T : Any>(private val release: (T) -> Unit) {
    private var current: T? = null
    fun claim(next: T) {
        if (current !== next) {
            val previous = current; current = next
            previous?.let(release)
        }
    }
    fun drop(value: T) { if (current === value) { current = null; release(value) } }
    /** #709: let go of whatever is playing now, e.g. before the full player starts. */
    fun releaseCurrent() { current?.let { current = null; release(it) } }
}
