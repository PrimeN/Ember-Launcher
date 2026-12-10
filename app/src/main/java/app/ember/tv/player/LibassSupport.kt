package app.ember.tv.player

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.SubtitleParser
import com.nuvio.tv.libass.media.AssHandler
import com.nuvio.tv.libass.media.parser.AssSubtitleParserFactory
import com.nuvio.tv.libass.media.render.AssRenderersFactory

/** Nuvio's CompatAssSubtitleParserFactory: SSA marked only in codecs still reaches libass. */
@OptIn(UnstableApi::class)
internal class EmberAssParsers(handler: AssHandler) : SubtitleParser.Factory {
    val delegate = AssSubtitleParserFactory(handler)
    override fun supportsFormat(format: Format) = delegate.supportsFormat(normalize(format))
    override fun getCueReplacementBehavior(format: Format) = delegate.getCueReplacementBehavior(normalize(format))
    override fun create(format: Format): SubtitleParser = delegate.create(normalize(format))
    private fun normalize(format: Format): Format =
        if (format.codecs == MimeTypes.TEXT_SSA && format.sampleMimeType != MimeTypes.TEXT_SSA)
            format.buildUpon().setSampleMimeType(MimeTypes.TEXT_SSA).build() else format
}

@OptIn(UnstableApi::class)
internal fun assParsers(handler: AssHandler) = EmberAssParsers(handler)

/**
 * Nuvio's withAssMkvSupportCompat: Matroska (stock, or the Dolby Vision extractor with its
 * transformer kept) becomes the libass-aware extractor; picture subtitles stay raw for the renderer.
 */
@OptIn(UnstableApi::class)
internal fun ExtractorsFactory.withAssMkvSupport(parsers: EmberAssParsers, handler: AssHandler): ExtractorsFactory {
    val delegate = this
    val extraction = app.ember.tv.player.nuvio.RenderTimeSubtitles.extractionParsers(parsers)
    fun swap(extractors: Array<androidx.media3.extractor.Extractor>): Array<androidx.media3.extractor.Extractor> {
        extractors.forEachIndexed { i, e ->
            when (e) {
                is app.ember.tv.player.nuvio.dvmkv.MatroskaExtractor -> extractors[i] =
                    app.ember.tv.player.nuvio.NuvioAssMatroskaExtractor(extraction, handler, dolbyVisionSampleTransformer = e.dolbyVisionSampleTransformer)
                is androidx.media3.extractor.mkv.MatroskaExtractor -> extractors[i] =
                    app.ember.tv.player.nuvio.NuvioAssMatroskaExtractor(extraction, handler)
            }
        }
        return extractors
    }
    return object : ExtractorsFactory {
        override fun createExtractors() = swap(delegate.createExtractors())
        override fun createExtractors(uri: android.net.Uri, responseHeaders: Map<String, List<String>>) =
            swap(delegate.createExtractors(uri, responseHeaders))
    }
}

/** Nuvio's DolbyVisionExtractorsFactory, configured from Ember's Dolby Vision choice at each prepare. */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.nuvioDolbyVision(defaults: ExtractorsFactory): ExtractorsFactory {
    fun current(): ExtractorsFactory {
        val hdr10 = codecs.dvAsHevc
        // #696: "Pass through untouched" leaves Profile 7 as it is; "Convert to DV 8.1" forces the full conversion.
        val mode = config.dolbyVision
        val convert = !hdr10 && mode != "native" && app.ember.tv.player.nuvio.DoviBridge.isAvailable()
        return app.ember.tv.player.nuvio.DolbyVisionExtractorsFactory(
            delegate = defaults,
            config = app.ember.tv.player.nuvio.DolbyVisionConversionConfig(active = convert, manualDv81 = convert && mode == "dv81"),
            stripDvRpu = hdr10,
            hdr10BaseLayerMode = hdr10,
        )
    }
    return object : ExtractorsFactory {
        override fun createExtractors() = current().createExtractors()
        override fun createExtractors(uri: android.net.Uri, responseHeaders: Map<String, List<String>>) =
            current().createExtractors(uri, responseHeaders)
    }
}

/**
 * nuvio-libass's renderer list (NuvioTV): its position renderer drives the overlay when frame
 * callbacks stop (tunneled playback). The subtitle delay goes to the handler ([assDelay]).
 */
@OptIn(UnstableApi::class)
internal fun assRenderers(handler: AssHandler, base: RenderersFactory): RenderersFactory = AssRenderersFactory(handler, base)

/**
 * NuvioTV's libass overlay: a SurfaceView over the picture, drawn from each video frame's
 * presentation time. Ember's own frame listener ([chain]) keeps running alongside it.
 */
@OptIn(UnstableApi::class)
internal fun PlayerActivity.attachAssOverlay(handler: AssHandler, container: android.view.ViewGroup) {
    val overlay = com.nuvio.tv.libass.media.widget.AssSubtitleSurfaceView(container.context, handler)
    handler.videoFrameCallback = { presentationTimeUs, releaseTimeNs -> overlay.requestRender(presentationTimeUs, releaseTimeNs) }
    container.addView(overlay, android.view.ViewGroup.LayoutParams(
        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
    handler.subtitleDelayUs = decoderManager.subtitleDelayUs
    decoderManager.assDelay = { us -> handler.subtitleDelayUs = us }
}

/** The handler's own frame listener, so Ember's listener can pass frames on to it. */
@OptIn(UnstableApi::class)
internal fun AssHandler.frameListener(): androidx.media3.exoplayer.video.VideoFrameMetadataListener? = runCatching {
    AssHandler::class.java.getDeclaredField("videoFrameMetadataListener").apply { isAccessible = true }
        .get(this) as androidx.media3.exoplayer.video.VideoFrameMetadataListener
}.getOrNull()
