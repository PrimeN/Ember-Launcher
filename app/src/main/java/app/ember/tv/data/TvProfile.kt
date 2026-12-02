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
    @Volatile private var watching = false

    fun caps(context: Context): Caps {
        val app = context.applicationContext
        watch(app)
        return cached ?: read(app).also { cached = it }
    }

    /** #538: a different TV, picture mode or sound system plugged in is read again on the next use. */
    private fun watch(app: Context) {
        if (watching) return
        watching = true
        runCatching {
            app.getSystemService(android.hardware.display.DisplayManager::class.java)?.registerDisplayListener(object : android.hardware.display.DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) { cached = null }
                override fun onDisplayRemoved(displayId: Int) { cached = null }
                override fun onDisplayChanged(displayId: Int) { cached = null }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        }
        runCatching {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, i: android.content.Intent?) { cached = null }
            }
            androidx.core.content.ContextCompat.registerReceiver(app, receiver,
                android.content.IntentFilter(android.media.AudioManager.ACTION_HDMI_AUDIO_PLUG), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun read(context: Context): Caps {
        val display = runCatching {
            context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val uhd = display?.supportedModes.orEmpty().any { it.physicalWidth >= 3840 }
        @Suppress("DEPRECATION")
        val hdrTypes = runCatching { display?.hdrCapabilities?.supportedHdrTypes?.toList() }.getOrNull().orEmpty()
        // #536: Dolby Vision only when the TV shows it and the box has a decoder for it.
        val dvDecoder = runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals("video/dolby-vision", true) }
            }
        }.getOrDefault(false)
        val dv = android.view.Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION in hdrTypes && dvDecoder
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
        // Without Dolby Vision, HDR10 copies first; a Dolby Vision one still plays when nothing else is left.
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

    /** Whether [url] comes over the internet: not a file, this TV, or an address on the home network. */
    fun internet(url: String?): Boolean {
        val uri = runCatching { java.net.URI(url ?: return false) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return false
        val host = uri.host?.lowercase()?.trim('[', ']') ?: return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host == "::1" || host.startsWith("fe80:") || (host.contains(':') && (host.startsWith("fd") || host.startsWith("fc")))) return false
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size == 4) {
            val (a, b) = parts
            if (a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254) || (a == 100 && b in 64..127)) return false
        }
        return true
    }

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
