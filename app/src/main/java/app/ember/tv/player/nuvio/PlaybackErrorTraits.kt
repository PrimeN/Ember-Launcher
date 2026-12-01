package app.ember.tv.player.nuvio

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource

// Nuvio KE (GPL v3): error classification helpers from PlayerRuntimeControllerErrorRecovery.kt.

internal fun isRetryablePlaybackError(error: PlaybackException): Boolean {
    return when (error.errorCode) {
        // --- Source / IO errors (the 2xxx range) ---
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, -> true

        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
            val httpCause = error.findCause<HttpDataSource.InvalidResponseCodeException>()
            if (httpCause != null) {
                val code = httpCause.responseCode
                !(code in DEAD_LINK_HTTP_RESPONSE_CODES)
            } else {
                true
            }
        }
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,

        // --- Decoder errors (often transient after pause/resume on some hardware) ---
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true

        // --- Behind-the-scenes / unexpected errors (often IllegalStateException / NPE) ---
        PlaybackException.ERROR_CODE_UNSPECIFIED -> {
            val cause = error.cause
            cause is IllegalStateException || cause is NullPointerException
        }

        // Media3's stuck-buffering watchdog: a loading deadlock, re-prepared on the same link.
        PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK -> error.isStuckBufferingWatchdog()

        else -> false
    }
}

/**
 * Audio-track failures that the safe-audio → audio-disabled fallback ladder can recover from.
 *
 * - [PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED] (5001): the AudioTrack could not be
 *   created (e.g. the requested passthrough/offload encoding is not actually accepted by the sink).
 * - [PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED] (5002): a write to the AudioTrack
 *   failed, most commonly with `AudioTrack.ERROR_DEAD_OBJECT` (-6) when an HDMI/audio-route
 *   renegotiation invalidates an E-AC-3/AC-3 passthrough or offload track mid-playback.
 *
 * Both are remedied by re-selecting audio with tunneling/passthrough off and the channel count
 * constrained to the device's capabilities (safe-audio mode), or by dropping audio entirely — so
 * a write failure must take the same recovery path as an init failure rather than landing on the
 * fatal error screen.
 *
 * [combinedMessage] is the concatenated exception/cause messages; the string checks are a safety
 * net for devices that surface the same failure under a generic error code.
 */
internal fun isAudioTrackFailure(errorCode: Int, combinedMessage: String): Boolean {
    if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) return true
    if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED) return true
    return combinedMessage.contains("audiotrack init failed", ignoreCase = true) ||
        combinedMessage.contains("audiotrack write failed", ignoreCase = true)
}

/**
 * The subset of [isAudioTrackFailure] that is a refused AudioTrack open (5001, or the init
 * message under a generic code): the only failure F3 may learn from. A 5002 write failure is a
 * track that opened and later died (DEAD_OBJECT on an HDMI renegotiation), so it says nothing
 * about whether the receiver takes the format (Register A2 P1).
 */
internal fun isAudioTrackInitFailure(errorCode: Int, combinedMessage: String): Boolean {
    if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) return true
    if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED) return false
    return combinedMessage.contains("audiotrack init failed", ignoreCase = true)
}

/**
 * Media3's stuck-buffering watchdog ("Playback stuck buffering and not loading", an
 * IllegalStateException surfaced as 8000 FAILED_RUNTIME_CHECK): the player sat buffering with a
 * near-empty buffer while the LoadControl had stopped loading (a deadlock, e.g. a byte target
 * met by one track; see the dvmkv MatroskaExtractor note). Not a decoder or audio fault: it takes
 * the same-link auto-retry (a fresh player on the second attempt), never the DV-conversion or
 * audio fallbacks, which would drop the stream to the HDR10 base layer or turn passthrough off
 * for nothing (upstream-sync Register A2 P2; upstream `0954ef772` guards the DV arm only).
 */
internal fun isStuckBufferingWatchdog(errorCode: Int, combinedMessage: String): Boolean {
    if (errorCode != PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK) return false
    return combinedMessage.contains("stuck buffering and not loading", ignoreCase = true)
}

internal fun PlaybackException.isStuckBufferingWatchdog(): Boolean =
    isStuckBufferingWatchdog(errorCode, causeChainText())

/** message, cause.message and cause.cause.message joined by spaces, for message matching. */
internal fun PlaybackException.causeChainText(): String = buildString {
    append(message ?: "")
    append(' ')
    append(cause?.message ?: "")
    append(' ')
    append(cause?.cause?.message ?: "")
}

internal fun PlaybackException.findInvalidResponseCodeException(): HttpDataSource.InvalidResponseCodeException? {
    var current: Throwable? = cause
    while (current != null) {
        if (current is HttpDataSource.InvalidResponseCodeException) return current
        current = current.cause
    }
    return null
}

/** 3003 from a container sniff no extractor matched (media3's UnrecognizedInputFormatException). */
internal fun PlaybackException.isUnrecognizedContainer(): Boolean =
    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
        findCause<androidx.media3.exoplayer.source.UnrecognizedInputFormatException>() != null

/**
 * The HTTP arm of the dead-source classification. 404/410 is certain-dead with
 * no probe value, so callers can advance without spending the 0.8.5
 * parsing-error probe on it.
 */
internal fun isDeadSourceHttpError(error: PlaybackException): Boolean {
    val http = error.findInvalidResponseCodeException()
    return http != null && (http.responseCode == 404 || http.responseCode == 410)
}
