package app.ember.tv.data

import kotlinx.serialization.Serializable

/**
 * One-press play (Settings > Play button): which source the Play button on a title screen picks.
 * Sources that break a rule are skipped; of the rest, the best by these preferences plays.
 */
@Serializable
data class PlayRules(
    /** Show the Play button on title screens. */
    val enabled: Boolean = true,
    /** Highest picture to pick: "4K", "FHD" or "HD". Sources above it are skipped. */
    val maxQuality: String = "4K",
    /** "dv" Dolby Vision first, "hdr" HDR10/HDR10+ first and Dolby Vision last, "sdr" SDR first, "any" no preference. */
    val hdr: String = "dv",
    /** Codecs to skip, e.g. AV1 on players that cannot decode it. */
    val avoidCodecs: Set<String> = emptySet(),
    /** Prefer Atmos, DTS:X and other lossless sound. */
    val bestAudio: Boolean = true,
    /** Only sources that start at once: your servers, cached debrid and direct links (no torrents, no un-cached). */
    val readyOnly: Boolean = true,
    /** Largest file in GB, 0 for no limit (large files need a fast connection). */
    val maxSizeGb: Int = 0,
    /** A copy on your own Plex, Jellyfin or Emby server wins when it meets the rules. */
    val serverFirst: Boolean = true,
    /** Best for this TV: picture, codecs, sound and size follow this TV and its connection ([TvProfile]). */
    val forThisTv: Boolean = false,
    /** #532: the language to play in, by English name ("French"); English is always accepted too. Null for no rule. */
    val language: String? = null,
) {
    companion object {
        val CODECS = listOf("AV1", "HEVC", "VP9", "H.264")
        val SIZES = listOf(0, 10, 20, 40, 80)
    }
}

object PlayPicker {
    private val notLanguages = setOf("Multi", "Dual Audio", "Dubbed")

    /**
     * #532: 3 in [language], 2 in English or several languages, 1 untagged (usually the original),
     * 0 only in other languages. Always 1 without a language rule.
     */
    internal fun languageScore(s: StreamOption, language: String?): Int {
        if (language == null) return 1
        val tags = s.info?.languages.orEmpty()
        val spoken = tags.filter { it !in notLanguages }.map { if (it == "Latino") "Spanish" else it }
        return when {
            language in spoken -> 3
            "English" in spoken || "Multi" in tags || "Dual Audio" in tags -> 2
            spoken.isEmpty() -> 1
            else -> 0
        }
    }

    /** A copy on your own media server (#689). */
    fun owned(s: StreamOption): Boolean = !s.serverRef.isNullOrBlank() || s.serverPlayback != null

    /** The source the Play button plays, or null when none meets the rules. */
    fun pick(addonSources: List<StreamOption>, serverSources: List<StreamOption>, r: PlayRules): StreamOption? {
        val maxRank = Quality.rank(r.maxQuality).takeIf { it > 0 } ?: 4
        fun codecKey(value: String) = StreamParser.codec(value).ifBlank { value.trim().uppercase(java.util.Locale.ROOT) }
        val excludedCodecs = r.avoidCodecs.mapTo(hashSetOf(), ::codecKey)
        fun ok(s: StreamOption): Boolean {
            if(s.url.isNullOrBlank() && s.infoHash.isNullOrBlank() && s.serverRef.isNullOrBlank() && s.serverPlayback==null)return false
            // #689: your own copy is favoured; the quality and size limits are for streams, not your server.
            val own = owned(s)
            if (!own && s.qualityRank > maxRank) return false
            if (excludedCodecs.isNotEmpty() && s.codec.isNotBlank() && codecKey(s.codec) in excludedCodecs) return false
            if (!own && r.maxSizeGb > 0 && (s.sizeGb ?: 0.0) > r.maxSizeGb) return false
            if (r.readyOnly && s.kind == SourceKind.UNCACHED) return false
            if (languageScore(s, r.language) == 0) return false
            return true
        }
        fun hdrScore(s: StreamOption): Int {
            val dv = s.hdr.contains("DV")
            val hdr = s.hdr.contains("HDR")
            return when (r.hdr) {
                "dv" -> when { dv -> 3; hdr -> 2; else -> 1 }
                "hdr" -> when { hdr && !dv -> 3; hdr -> 2; dv -> 0; else -> 1 }
                "sdr" -> if (s.hdr.isBlank()) 2 else 1
                else -> 0
            }
        }
        fun audioScore(s: StreamOption): Int = if (!r.bestAudio) 0 else when (StreamParser.audio(s.audio).ifBlank { s.audio.substringBefore(' ') }.uppercase(java.util.Locale.ROOT)) {
            "ATMOS", "DTS:X" -> 5
            "TRUEHD", "DTS-HD MA" -> 4
            "DTS-HD" -> 3
            "DD+", "DTS" -> 2
            "DD", "DD 5.1" -> 1
            else -> 0
        }
        // A TV in another language plays its own language first; English and untagged copies after.
        val ownFirst = r.language != null && r.language != "English"
        val order = compareByDescending<StreamOption> { if (r.serverFirst && it.serverRef != null) 1 else 0 }
            .thenByDescending { if (ownFirst && languageScore(it, r.language) == 3) 1 else 0 }
            .thenByDescending { it.qualityRank }
            .thenByDescending { hdrScore(it) }
            .thenByDescending { audioScore(it) }
            .thenBy { when (it.kind) { SourceKind.DIRECT -> 0; SourceKind.WEB -> 1; else -> 2 } }
            .thenByDescending { it.seeders ?: 0 }
            .thenByDescending { it.sizeGb ?: 0.0 }
        return (serverSources.asSequence()+addonSources.asSequence()).filter(::ok).minWithOrNull(order)
    }

    /**
     * Why [pick] found nothing (#145), for the Play button: the rule that turned away the most
     * sources, in a few words. Null when there are no sources or one qualifies.
     */
    fun reason(addonSources: List<StreamOption>, serverSources: List<StreamOption>, r: PlayRules): String? {
        val all = serverSources + addonSources
        if (all.isEmpty() || pick(addonSources, serverSources, r) != null) return null
        val maxRank = Quality.rank(r.maxQuality).takeIf { it > 0 } ?: 4
        fun codecKey(value: String) = StreamParser.codec(value).ifBlank { value.trim().uppercase(java.util.Locale.ROOT) }
        val excludedCodecs = r.avoidCodecs.mapTo(hashSetOf(), ::codecKey)
        val counts = all.groupingBy { s ->
            when {
                s.url.isNullOrBlank() && s.infoHash.isNullOrBlank() && s.serverRef.isNullOrBlank() && s.serverPlayback == null -> "none can play here"
                s.qualityRank > maxRank -> "none at ${r.maxQuality} or lower"
                excludedCodecs.isNotEmpty() && s.codec.isNotBlank() && codecKey(s.codec) in excludedCodecs -> "all use codecs you skip"
                r.maxSizeGb > 0 && (s.sizeGb ?: 0.0) > r.maxSizeGb -> "all over ${r.maxSizeGb} GB"
                r.readyOnly && s.kind == SourceKind.UNCACHED -> "none ready to play at once"
                languageScore(s, r.language) == 0 -> "none in ${r.language ?: "English"}"
                else -> "none matches your rules"
            }
        }.eachCount()
        return counts.maxByOrNull { it.value }?.key
    }

    /** "4K · DV · Atmos · Plex" for the button. */
    fun describe(s: StreamOption): String =
        listOf(s.qualityLabel, s.hdr, s.audio, if (s.serverRef != null) s.addonName else "").filter { it.isNotBlank() }.joinToString(" · ")
}
