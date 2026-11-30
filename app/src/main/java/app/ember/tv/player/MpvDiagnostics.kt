package app.ember.tv.player

/** Playback-thread observations. A projected timeline never updates these values. */
internal class MpvDiagnostics(private val now: () -> Long) {
    private var position: Long? = null
    private var positionAt: Long? = null
    private var queryAt: Long? = null
    private var sampleAt: Long? = null
    var paused: Boolean? = null

    fun resetFile() {
        position = null
        positionAt = null
        sampleAt = null
    }

    fun receivedPosition(ms: Long, receivedAt: Long) {
        position = ms
        positionAt = receivedAt
    }

    fun beginQuery(): Boolean {
        if (queryAt != null) return false
        queryAt = now()
        return true
    }

    fun finishQuery(sampledAt: Long?) {
        queryAt = null
        if (sampledAt != null) sampleAt = sampledAt
    }

    fun snapshot(): MpvDiagnosticStatus {
        val current = now()
        fun age(at: Long?) = at?.let { (current - it).coerceAtLeast(0) }
        return MpvDiagnosticStatus(position, age(positionAt), age(queryAt), age(sampleAt), paused)
    }
}

internal data class MpvDiagnosticStatus(
    val positionMs: Long?,
    val positionAgeMs: Long?,
    val queryAgeMs: Long?,
    val sampleAgeMs: Long?,
    val paused: Boolean?,
) {
    fun positionLabel(): String {
        val position = positionMs ?: return "No update"
        val age = positionAgeMs ?: return "No update"
        return "${PlaybackErrors.clock(position)} · ${ageLabel(age)} ago"
    }

    fun queryLabel(): String = when {
        queryAgeMs != null && (sampleAgeMs == null || queryAgeMs >= 1_000) ->
            "Waiting ${ageLabel(queryAgeMs)}"
        sampleAgeMs != null -> "Read ${ageLabel(sampleAgeMs)} ago"
        else -> "No sample"
    }

    private fun ageLabel(ageMs: Long) = if (ageMs < 1_000) "<1 s" else "${ageMs / 1_000} s"
}
