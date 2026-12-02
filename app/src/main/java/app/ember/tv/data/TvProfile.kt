package app.ember.tv.data

import android.content.Context

/**
 * "Best for this TV" on the Play button: what this TV and its connection can play, turned into
 * Play rules. The screen sets the highest picture and HDR kind, the box's hardware decoders the
 * codecs to skip, the sound output whether lossless sound comes first, and the measured internet
 * speed the largest file for the title's length.
 */
object TvProfile {
    data class Caps(val uhd: Boolean, val dolbyVision: Boolean, val hdr: Boolean, val av1: Boolean, val hevc: Boolean, val lossless: Boolean)

    @Volatile private var cached: Caps? = null

    fun caps(context: Context): Caps = cached ?: read(context.applicationContext).also { cached = it }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun read(context: Context): Caps {
        val display = runCatching {
            context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val uhd = display?.supportedModes.orEmpty().any { it.physicalWidth >= 3840 }
        @Suppress("DEPRECATION")
        val hdrTypes = runCatching { display?.hdrCapabilities?.supportedHdrTypes?.toList() }.getOrNull().orEmpty()
        val dv = android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes
        val hdr = hdrTypes.any { it == android.view.Display.HdrCapabilities.HDR_TYPE_HDR10 || it == android.view.Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS }
        fun hardware(mime: String) = runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(mime, true) } &&
                    (android.os.Build.VERSION.SDK_INT < 29 || info.isHardwareAccelerated)
            }
        }.getOrDefault(false)
        val audio = runCatching {
            androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context, androidx.media3.common.AudioAttributes.DEFAULT, null)
        }.getOrNull()
        val lossless = audio != null && (audio.supportsEncoding(androidx.media3.common.C.ENCODING_DOLBY_TRUEHD) ||
            audio.supportsEncoding(androidx.media3.common.C.ENCODING_DTS_HD) || audio.supportsEncoding(androidx.media3.common.C.ENCODING_E_AC3_JOC))
        return Caps(uhd, dv, hdr || dv, hardware("video/av01"), hardware("video/hevc"), lossless)
    }

    /** [base] with the picture, codec, sound and size rules this TV and connection call for. */
    fun rules(base: PlayRules, caps: Caps, speedMbps: Double?, runtimeMin: Int?): PlayRules = base.copy(
        maxQuality = if (caps.uhd) "4K" else "FHD",
        hdr = when { caps.dolbyVision -> "dv"; caps.hdr -> "hdr"; else -> "sdr" },
        avoidCodecs = buildSet { if (!caps.av1) add("AV1"); if (!caps.hevc) add("HEVC") },
        bestAudio = caps.lossless,
        maxSizeGb = maxSizeGb(speedMbps, runtimeMin),
        language = tvLanguage(),
    )

    /** #532: the TV's language (the app follows it), by its English name; English when it can't be named. */
    fun tvLanguage(locale: java.util.Locale = java.util.Locale.getDefault()): String =
        locale.getDisplayLanguage(java.util.Locale.ENGLISH).substringBefore(" ").takeIf { it.isNotBlank() && it != locale.language } ?: "English"

    /** The largest file that streams at 70% of [speedMbps] for [runtimeMin]; 0 (no limit) when either is unknown. */
    fun maxSizeGb(speedMbps: Double?, runtimeMin: Int?): Int {
        if (speedMbps == null || speedMbps <= 0 || runtimeMin == null || runtimeMin <= 0) return 0
        return (speedMbps * 0.7 * runtimeMin * 60 / 8000).toInt().coerceAtLeast(1)
    }

    /** A short summary for Settings: "4K · Dolby Vision · lossless sound · 120 Mbps". */
    fun describe(caps: Caps, speedMbps: Double?): String = listOfNotNull(
        if (caps.uhd) "4K" else "1080p",
        when { caps.dolbyVision -> "Dolby Vision"; caps.hdr -> "HDR10"; else -> "SDR" },
        if (caps.av1) null else "no AV1",
        if (caps.lossless) "lossless sound" else null,
        speedMbps?.let { "${it.toInt()} Mbps" } ?: "speed measured after the next playback",
    ).joinToString(" · ")
}

/** The connection speed seen while playing, kept between sessions for the Play button's size limit. */
object ConnectionSpeed {
    private const val FILE = "ember_connection"
    @Volatile private var lastSaved = 0L

    /** The recent download speed in Mbps, or null before any playback measured it. */
    fun mbps(context: Context): Double? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getFloat("mbps", 0f).takeIf { it > 0f }?.toDouble()

    /** Folds a bitrate estimate (bits per second) into the average, at most every 30 seconds. */
    fun record(context: Context, bitsPerSecond: Long) {
        val now = System.currentTimeMillis()
        if (bitsPerSecond <= 0 || now - lastSaved < 30_000) return
        lastSaved = now
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val sample = bitsPerSecond / 1_000_000f
        val old = sp.getFloat("mbps", 0f)
        sp.edit().putFloat("mbps", if (old <= 0f) sample else old * 0.7f + sample * 0.3f).apply()
    }
}
