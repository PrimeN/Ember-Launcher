package app.ember.tv.player

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Clock
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.text.TextOutput

internal fun authoredAssEnabled(authoredStyles: Boolean, systemStyle: Boolean): Boolean =
    authoredStyles && !systemStyle

/** libass (NuvioTV's nuvio-libass) for the built-in engine; false if its native library is missing. */
internal fun nativeAssAvailable(): Boolean = runCatching { com.nuvio.tv.libass.Ass().release(); true }.getOrDefault(false)

/**
 * Renders an external script from the video clock without replacing the video source
 * (nuvio-libass's bitmap path): one full-frame picture cue per change.
 */
@OptIn(UnstableApi::class)
internal class AssOverlay(context: Context, script: String, output: TextOutput, private val onFailure: () -> Unit) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("ember-ass").apply { start() }
    private val worker = Handler(thread.looper)
    private val frameToken = Any()
    private val out = output
    @Volatile private var closed = false
    private var ass: com.nuvio.tv.libass.Ass? = null
    private var track: com.nuvio.tv.libass.AssTrack? = null
    private var render: com.nuvio.tv.libass.AssRender? = null
    private var frameSize = Size.UNKNOWN
    /** Worker thread only: the last picture libass reported unchanged, never handed to the view. */
    private var scratch: android.graphics.Bitmap? = null

    init {
        NativePlayerFiles.prepare(context.applicationContext)
        worker.post {
            if (closed) return@post
            useRenderer {
                val library = com.nuvio.tv.libass.Ass()
                val t = library.createTrack()
                val bytes = script.toByteArray(Charsets.UTF_8)
                t.readBuffer(bytes, 0, bytes.size)
                val r = library.createRender()
                r.setTrack(t)
                ass = library; track = t; render = r
            }
        }
    }

    fun draw(timeUs: Long, width: Int, height: Int) {
        if (closed || width <= 0 || height <= 0) return
        worker.removeCallbacksAndMessages(frameToken)
        worker.postAtTime({ render(timeUs, Size(width, height)) }, frameToken, SystemClock.uptimeMillis())
    }

    private fun render(timeUs: Long, size: Size) {
        if (closed) return
        val r = render ?: return
        useRenderer {
            val resized = size != frameSize
            if (resized) {
                frameSize = size
                r.setStorageSize(size.width, size.height)
                r.setFrameSize(size.width, size.height)
            }
            // Drawn at most at 1080p height; the cue scales it to the screen.
            val scale = minOf(1f, 1080f / size.height)
            val w = (size.width * scale).toInt().coerceAtLeast(1)
            val h = (size.height * scale).toInt().coerceAtLeast(1)
            // An unchanged frame leaves its picture unused: it is cleared and drawn into next time instead of a new one.
            val bitmap = scratch?.takeIf { it.width == w && it.height == h }?.also { it.eraseColor(android.graphics.Color.TRANSPARENT) }
                ?: android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { scratch?.recycle() }
            scratch = null
            if (scale < 1f) r.setFrameSize(bitmap.width, bitmap.height)
            val changed = r.renderFrameBitmap(timeUs / 1000L, bitmap)
            if (changed == 0 && !resized) { scratch = bitmap; return@useRenderer }
            val cues = if (changed < 0) emptyList() else listOf(
                androidx.media3.common.text.Cue.Builder()
                    .setBitmap(bitmap)
                    .setPosition(0f).setPositionAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_START)
                    .setLine(0f, androidx.media3.common.text.Cue.LINE_TYPE_FRACTION).setLineAnchor(androidx.media3.common.text.Cue.ANCHOR_TYPE_START)
                    .setSize(1f).setBitmapHeight(1f)
                    .build()
            )
            main.post { if (!closed) out.onCues(CueGroup(cues, timeUs)) }
        }
    }

    private fun useRenderer(action: () -> Unit) {
        try {
            action()
        } catch (_: Exception) {
            main.post { if (!closed) onFailure() }
        } catch (_: LinkageError) {
            main.post { if (!closed) onFailure() }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        worker.removeCallbacksAndMessages(frameToken)
        worker.post {
            try {
                render?.release(); track?.release(); ass?.release()
            } finally {
                render = null; track = null; ass = null
                scratch?.recycle(); scratch = null
                thread.quitSafely()
            }
        }
    }
}

/** One complete ASS script at time zero. libass reads event timestamps from the script itself. */
@OptIn(UnstableApi::class)
internal class AssScriptStream(private val format: Format, private val script: ByteArray) : SampleStream {
    private var sentFormat = false
    private var sentScript = false

    fun rewind() { sentScript = false }

    override fun isReady() = true
    override fun maybeThrowError() = Unit
    override fun skipData(positionUs: Long) = 0

    override fun readData(holder: FormatHolder, buffer: DecoderInputBuffer, readFlags: Int): Int {
        if (!sentFormat || readFlags and SampleStream.FLAG_REQUIRE_FORMAT != 0) {
            holder.format = format
            sentFormat = true
            return C.RESULT_FORMAT_READ
        }
        if (sentScript) {
            buffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
        } else {
            buffer.timeUs = 0
            buffer.addFlag(C.BUFFER_FLAG_KEY_FRAME)
            if (readFlags and SampleStream.FLAG_OMIT_SAMPLE_DATA == 0) {
                buffer.ensureSpaceForWrite(script.size)
                buffer.data?.put(script)
            }
            if (readFlags and SampleStream.FLAG_PEEK == 0) sentScript = true
        }
        return C.RESULT_BUFFER_READ
    }
}
