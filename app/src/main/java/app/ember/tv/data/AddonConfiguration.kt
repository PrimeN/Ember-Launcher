package app.ember.tv.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A failed encryption/write/readback keeps the original configuration; there is no new plaintext fallback. */
internal class AddonConfiguration(
    private val read: () -> String?, private val writeEncrypted: (String) -> Boolean,
    private val legacy: () -> List<String>, private val hasLegacy: () -> Boolean, private val removeLegacy: () -> Unit,
    /** A list was saved encrypted but cannot be opened now (as opposed to never saved). */
    private val unreadable: () -> Boolean = { false },
) {
    fun load(): List<String> {
        val raw = runCatching { read() }
        val text = raw.getOrNull()
        val saved = text?.let { runCatching { Json.decodeFromString<List<String>>(it) }.getOrNull() }
        if (saved != null) { if (hasLegacy()) removeLegacy(); return saved }
        // Saved but unreadable: no addons until it can be read again, and the saved copy is left as it is.
        if (raw.isFailure || text != null || unreadable()) return emptyList()
        val previous = legacy()
        if (hasLegacy()) save(previous)
        return previous
    }
    fun save(value: List<String>): Boolean = runCatching {
        val text = Json.encodeToString(value)
        if (!writeEncrypted(text) || read() != text) return false
        removeLegacy()
        true
    }.getOrDefault(false)
}
