package app.ember.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import java.util.WeakHashMap

/**
 * Decoder choice for the built-in engine (Nuvio's Media3 fork). AUTO follows the device;
 * HARDWARE and SOFTWARE pick among MediaCodec decoders; FFMPEG means the FFmpeg/libdav1d
 * extension decoders (audio, and AV1 video). Other video that needs FFmpeg moves to the
 * compatibility engine, as Nuvio does.
 */
enum class DecoderMode { AUTO, HARDWARE, SOFTWARE, FFMPEG }

/** Holds the current decoder modes and subtitle timing for one player. */
@OptIn(UnstableApi::class)
class DecoderManager {
    @Volatile var videoMode: DecoderMode = DecoderMode.AUTO
        private set
    @Volatile var audioMode: DecoderMode = DecoderMode.AUTO
        private set
    /** Embedded subtitles: positive shows them later. */
    @Volatile var subtitleDelayUs: Long = 0
        set(value) { field = value; assDelay?.invoke(value) }
    /** The libass overlay's delay, when one is drawing ASS. */
    @Volatile var assDelay: ((Long) -> Unit)? = null
    /** Subtitle clock rate (1.0 = as authored). */
    @Volatile var subtitleSpeed: Float = 1f
    private var player: Player? = null
    private var aliases: List<Player> = emptyList()

    /** Binds to [p]; [fronts] are players that front it (the engine's proxy), so settings made through them reach this manager. */
    fun attach(p: Player, vararg fronts: Player) {
        detach()
        player = p
        aliases = fronts.toList()
        synchronized(managers) {
            managers[p] = this
            aliases.forEach { managers[it] = this }
        }
    }

    fun detach() {
        synchronized(managers) {
            player?.let { if (managers[it] === this) managers.remove(it) }
            aliases.forEach { if (managers[it] === this) managers.remove(it) }
        }
        player = null
        aliases = emptyList()
    }

    fun selectVideoDecoder(mode: DecoderMode) {
        if (videoMode == mode) return
        videoMode = mode
        reselect(C.TRACK_TYPE_VIDEO)
    }

    fun selectAudioDecoder(mode: DecoderMode) {
        if (audioMode == mode) return
        audioMode = mode
        reselect(C.TRACK_TYPE_AUDIO)
    }

    /** Re-creates the decoder by turning the track type off and on again. */
    private fun reselect(type: Int) {
        val p = player ?: return
        val params = p.trackSelectionParameters
        if (params.disabledTrackTypes.contains(type)) return
        p.trackSelectionParameters = params.buildUpon().setTrackTypeDisabled(type, true).build()
        p.trackSelectionParameters = params
    }

    /** Subtitle position for a playback position: the playhead scaled by the rate, then the delay (as mpv's). */
    internal fun subtitlePositionUs(positionUs: Long): Long {
        val rate = SubtitleTiming.rate(subtitleSpeed)
        val scaled = if (rate == 1f) positionUs else (positionUs * rate.toDouble()).toLong()
        return (scaled - subtitleDelayUs).coerceAtLeast(0L)
    }

    internal companion object {
        val managers = WeakHashMap<Player, DecoderManager>()
        fun of(p: Player): DecoderManager? = synchronized(managers) { managers[p] }
    }
}

/** Subtitle delay of the built-in engine, in milliseconds (positive shows them later). */
var Player.subtitleDelayMilliseconds: Long
    get() = (DecoderManager.of(this)?.subtitleDelayUs ?: 0L) / 1000L
    set(value) { DecoderManager.of(this)?.subtitleDelayUs = value * 1000L }

/** Subtitle clock rate of the built-in engine. */
var Player.subtitleSpeed: Float
    get() = DecoderManager.of(this)?.subtitleSpeed ?: 1f
    set(value) { DecoderManager.of(this)?.subtitleSpeed = value }

/** Nuvio's SubtitleOffsetRenderer, driven by the manager's delay and speed. */
@OptIn(UnstableApi::class)
internal class SubtitleOffsetRenderer(base: Renderer, private val manager: DecoderManager) : ForwardingRenderer(base) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
        super.render(manager.subtitlePositionUs(positionUs), elapsedRealtimeUs)
}
