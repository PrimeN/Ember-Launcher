package app.ember.tv.player

import androidx.core.net.toUri

import android.content.*
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.*
import android.view.*
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import java.security.KeyStore
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** libmpv exposed through Media3's Player contract, so Ember keeps its existing TV controls. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class MpvPlayer(private val context: Context, val source: EngineSource, private val config: PlaybackConfig,
    private val initialPosition: Long, initialParameters: TrackSelectionParameters) : SimpleBasePlayer(Looper.getMainLooper()), MPVLib.EventObserver {
    private val handler=Handler(Looper.getMainLooper())
    private var closed=false
    private val work = MpvWorkQueue({ result -> onMain(result) }, { fail() })
    private var fileGeneration = 0L
    private var refreshPending = false
    private var refreshAgain = false
    private var trackInfo = MpvTrackInfo()
    private var nativeChapters = emptyList<app.ember.tv.mediaserver.Chapter>()
    private var selectedSecondaryId: Int? = null
    private var mpvSoftwareVideo = false
    private var liveInfo: MpvLiveStats? = null
    private val telemetry = MpvDiagnostics(SystemClock::elapsedRealtime)
    private var diagnosticsData = emptyMap<String, String>()
    private var fileLoadingInfoPending = false
    // #311: how Compatibility playback decodes video.
    private var requestedDecoderProfile=config.compatibilityDecoder
    private var allowHi10p=config.hi10pFallback
    private var appliedDecoder:NativeDecoderChoice?=null
    private var manualSoftwareVideo: Boolean? = null
    private var navigationSeek = false
    private var approximateSeek = false
    private var requestedEffects = config.audioEffects
    private var appliedEffects: String? = null
    private var currentVideoMime: String? = null
    private var deinterlacing=config.deinterlacing
    private var native=run {NativePlayerFiles.prepare(context);MPVLib.create(context)} ?: error("Compatibility player could not start.")
    // gpu-next by default; if it cannot start or fails on a file, one retry on the stable gpu renderer.
    private val rendererSession=RendererSession(RendererPolicy.initial(config.compatibilityRenderer))
    private val renderer get()=rendererSession.active
    private var status=Player.STATE_IDLE
    private var wanted=false
    private var focusPaused=false
    private var busy=false
    private var error:PlaybackException?=null
    private var position=initialPosition
    private var partPosition=0L
    private var buffered=0L
    private var repeat=Player.REPEAT_MODE_OFF
    private var playback=PlaybackParameters.DEFAULT
    private var parameters=initialParameters
    private var gain=1f
    private var boostGain=1.0
    private var ducked=false
    private var size=VideoSize.UNKNOWN
    private var tracks=Tracks.EMPTY
    private var rendered=false
    private var seekable=!source.live
    private var loading=true
    private var stopping=false
    // A load error ends one file; a later load or an intentional stop must not inherit it.
    private val fileEvents=NativeFileEvents({task,delay->handler.postDelayed(task,delay)},
        {!closed&&!stopping&&status!=Player.STATE_ENDED},{checkFileFailure()})
    private var pcmAttempted=false
    private var transport:NativeHttpTransport?=null
    private var output:Any?=null
    private var holder:SurfaceHolder?=null
    private var mpvSurfaceView: MpvSurfaceView? = null
    private var videoSurface: Surface? = null
    private var pendingLoad: Pair<Int, Long>? = null
    private var texture:TextureView?=null
    private var ownedSurface:Surface?=null
    private val retiredSurfaces = mutableListOf<Surface>()
    private val descriptors=mutableListOf<ParcelFileDescriptor>()
    private val temporary=mutableListOf<File>()
    private val durations=source.durations.toMutableList()
    var partIndex=0;private set
    private var pendingSeek=initialPosition
    private var waitingSeek=true
    private var secondaryLanguage:String?=null
    private var additionalAudio:String?=source.audio
    private var wholeTitleAudio=false
    private var audioOffset=0L
    private var externalSubtitle:File?=null
    private var externalGlobal=false
    private var subtitleOffset=0L
    private var subtitleRate=1f
    private var previousTextureListener:TextureView.SurfaceTextureListener?=null
    private var surfaceSize=androidx.media3.common.util.Size.UNKNOWN
    private val audioManager=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setOnAudioFocusChangeListener({ change ->
            if(!closed) { when(change) {
                    AudioManager.AUDIOFOCUS_GAIN -> {focusPaused=false;ducked=false}
                    AudioManager.AUDIOFOCUS_LOSS -> {wanted=false;focusPaused=false;ducked=false}
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> ducked=true
                    else -> focusPaused=true }
                applyVolume();setBoolean("pause",!wanted||focusPaused);invalidateState() }
        },handler).build()
    private val noisy=object:BroadcastReceiver() {override fun onReceive(c:Context,i:Intent){if(i.action==AudioManager.ACTION_AUDIO_BECOMING_NOISY)playWhenReady=false}}
    private val callback=object:SurfaceHolder.Callback {
        override fun surfaceCreated(h:SurfaceHolder){if(!closed && holder === h)show(h.surface,h.surfaceFrame.width(),h.surfaceFrame.height())}
        override fun surfaceChanged(h:SurfaceHolder,f:Int,w:Int,height:Int){if(!closed && holder === h){setString("android-surface-size","${w}x$height");surfaceSize=androidx.media3.common.util.Size(w,height);invalidateState()}}
        override fun surfaceDestroyed(h:SurfaceHolder){if(!closed && holder === h)hide(synchronous = true)}
    }
    private val textureCallback=object:TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(t:android.graphics.SurfaceTexture,w:Int,h:Int) {if(!closed){retireOwnedSurface();ownedSurface=Surface(t);show(ownedSurface!!,w,h);surfaceSize=androidx.media3.common.util.Size(w,h);invalidateState()}}
        override fun onSurfaceTextureSizeChanged(t:android.graphics.SurfaceTexture,w:Int,h:Int) {if(!closed){setString("android-surface-size","${w}x$h");surfaceSize=androidx.media3.common.util.Size(w,h);invalidateState()}}
        override fun onSurfaceTextureDestroyed(t:android.graphics.SurfaceTexture):Boolean {if(!closed){hide(synchronous = true);retireOwnedSurface()};return true}
        override fun onSurfaceTextureUpdated(t:android.graphics.SurfaceTexture) {}
    }
    private fun initializeNative() {
            // mpv's own log can carry stream links and headers; it is never requested.
            check(native.requestLogMessages("no")>=0) {"mpv log suppression unavailable"}
            fun option(k:String,v:String) { check(native.setOptionString(k,v)>=0) { "Compatibility player option unavailable: $k" } }
            option("config","no");option("load-scripts","no");option("ytdl","no")
            option("msg-level","all=no");option("terminal","no");option("osd-level","0");option("input-default-bindings","no")
            // Nuvio's output setup: the renderer is chosen before init and only gets a picture once a
            // surface is attached (force-window follows the surface), so no file loads without one.
            option("profile","fast")
            option("vo",renderer);option("force-window","no");option("gpu-context","android");option("opengl-es","yes")
            native.setOptionString("hwdec-codecs","h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
            native.setOptionString("audio-set-media-role","yes")
            option("hwdec",NativeDecoderProfile.choose(requestedDecoderProfile,null,"inherit",config.ffmpegVideo=="always",deinterlacing,false,false,allowHi10p).hardware)
            option("ao","audiotrack,opensles")
            option("load-unsafe-playlists","no");option("access-references","no")
            option("tls-verify","yes");option("tls-ca-file",caFile().absolutePath)
            option("keep-open","yes");option("idle","yes");option("cache","yes")
            // #309: custom buffering replaces the defaults; the read time limit always applies.
            if(config.stream.custom)StreamConfig.plan(context,config).nativeOptions().forEach {(key,value)->option(key,value)}
            else {option("demuxer-max-bytes",(48L*1024*1024).toString());option("demuxer-max-back-bytes",(16L*1024*1024).toString())
                option("network-timeout",config.stream.normalized().readSeconds.toString())}
            // #593: MPV's own cache on storage when it's on; skipped quietly if this build lacks an option.
            StreamDiskCache.mpvOptions(context,config.stream.diskCacheMb,source).forEach {(key,value)->runCatching {native.setOptionString(key,value)}}
            option("audio-pitch-correction","yes");option("volume-max","400")
            if(source.audioLanguages.isNotEmpty())option("alang",source.audioLanguages.joinToString(","))
            if(source.subtitleLanguages.isNotEmpty())option("slang",source.subtitleLanguages.joinToString(","))
            // Nuvio Arc: mpv sends bitstreams in a 48 kHz carrier, so only AC-3 and the DTS core fit; E-AC-3,
            // TrueHD and DTS-HD (192 kHz) are decoded to multichannel PCM instead of being refused at the output.
            if(config.passthrough) {
                val allowed=when(config.passthroughMode) {
                    "manual"->config.formats.mapNotNull { when(it){"ac3"->"ac3";"dts","dtshd"->"dts";else->null} }.distinct()
                    else->listOf("ac3","dts")
                }
                if(allowed.isNotEmpty())option("audio-spdif",allowed.joinToString(","))
            }
            native.init();native.addObserver(this)
            listOf("time-pos","duration","demuxer-cache-time").forEach {native.observeProperty(it,MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)}
            listOf("pause","paused-for-cache","eof-reached","seekable").forEach {native.observeProperty(it,MPVLib.MpvFormat.MPV_FORMAT_FLAG)}
            listOf("track-list","video-params","audio-out-params").forEach {native.observeProperty(it,MPVLib.MpvFormat.MPV_FORMAT_NONE)}
            // #717: the output channel count comes as an event, so menus never wait on mpv for it.
            native.observeProperty("audio-out-params/channel-count",MPVLib.MpvFormat.MPV_FORMAT_INT64)
    }
    init {
        try {
            transport=NativeHttpTransport(source.headers,source.urls+listOfNotNull(source.audio),timing=config.stream)
            rendererSession.initialize({initializeNative()},{
                native.destroy()
                native=MPVLib.create(context) ?: throw IllegalStateException("Stable renderer unavailable")
                appliedDecoder=null
            })
            if(Build.VERSION.SDK_INT>=33)context.registerReceiver(noisy,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("DEPRECATION") context.registerReceiver(noisy,IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            picture(config.deband, config.interpolation, config.scaler, config.deinterlacing)
        } catch(e:Throwable) {transport?.close();native.destroy();throw e}
    }
    private fun caFile():File {
        val file=File(context.cacheDir,"player-ca.pem")
        val factory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
        val certificates=factory.trustManagers.filterIsInstance<X509TrustManager>().flatMap {it.acceptedIssuers.toList()}
        check(certificates.isNotEmpty()) {"System certificate store unavailable."}
        file.writeText(certificates.joinToString("\n") {"-----BEGIN CERTIFICATE-----\n"+java.util.Base64.getMimeEncoder(64,byteArrayOf(10)).encodeToString(it.encoded)+"\n-----END CERTIFICATE-----"})
        return file
    }
    val partOffset get()=prefix(partIndex)
    private fun prefix(index:Int):Long {var sum=0L;for(i in 0 until minOf(index,durations.size))sum+=durations[i]?:0L;return sum}
    private fun total():Long = if(durations.all {it!=null&&it>0})durations.sumOf {it!!} else source.durationMs?.takeIf {it>0} ?: C.TIME_UNSET
    private fun uri(value:String):String {
        if(value.startsWith("http://")||value.startsWith("https://"))return transport!!.expose(value)
        if(!value.startsWith("content://"))return value
        val fd=context.contentResolver.openFileDescriptor(value.toUri(),"r") ?: error("File permission is unavailable.")
        descriptors+=fd;return "fd://${fd.fd}"
    }
    private fun load(index:Int,at:Long=0) {
        pendingLoad = null
        resetPicture()
        fileGeneration++
        fileLoadingInfoPending = false
        nativeChapters = emptyList()
        selectedSecondaryId = null
        liveInfo = null
        telemetry.resetFile()
        diagnosticsData = emptyMap()
        trackInfo = MpvTrackInfo()
        tracks = Tracks.EMPTY
        currentVideoMime = null
        size = VideoSize.UNKNOWN
        if(index!=partIndex&&!externalGlobal)externalSubtitle=null
        partIndex=index;pendingSeek=at;waitingSeek=true;position=at;loading=true;status=Player.STATE_BUFFERING;busy=true;stopping=false
        val filename = uri(source.urls[index])
        work.execute {
            native.setPropertyBoolean("pause", true)
            native.command(arrayOf("loadfile", filename, "replace"))
        }
        invalidateState()
    }

    // NuvioTV's mpv startup watchdog: no surface in 8 s, idle 4 s after loading, no cache growth in
    // 20 s or no start in 30 s ends the start as an error (the player then moves on).
    private var startupCounters = app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.Counters()
    private var startupGeneration = -1L
    private var startupCacheSec = 0.0
    @Volatile private var startupIdle = false
    private val startupTick = object : Runnable {
        override fun run() {
            if (closed || stopping || (!loading && pendingLoad == null)) return
            work.query({ native.getPropertyBoolean("idle-active") == true }) { idle -> startupIdle = idle }
            val cacheSec = (buffered - prefix(partIndex)).coerceAtLeast(0L) / 1000.0
            val progressing = app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.cacheIsProgressing(startupCacheSec, cacheSec)
            if (cacheSec > startupCacheSec) startupCacheSec = cacheSec
            val step = app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.step(app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.Input(
                enabled = true, waitingForSurface = pendingLoad != null, idleActive = startupIdle && pendingLoad == null,
                cacheProgressing = progressing, counters = startupCounters))
            startupCounters = step.counters
            if (step.action == app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.Action.Continue) {
                handler.postDelayed(this, app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.POLL_INTERVAL_MS)
            } else fail(PlaybackException.ERROR_CODE_TIMEOUT)
        }
    }
    private fun watchStartup() {
        if (startupGeneration == fileGeneration) return
        startupGeneration = fileGeneration
        startupCounters = app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.Counters()
        startupCacheSec = 0.0; startupIdle = false
        handler.removeCallbacks(startupTick)
        handler.postDelayed(startupTick, app.ember.tv.player.nuvio.MpvStartupWatchdogPolicy.POLL_INTERVAL_MS)
    }

    private fun prepareSource(index: Int, at: Long) {
        watchStartup()
        if (videoSurface == null && (output != null || mpvSurfaceView?.view?.parent != null)) {
            pendingLoad = index to at
            position = at
            busy = true
            status = Player.STATE_BUFFERING
            invalidateState()
        } else {
            load(index, at)
        }
    }

    private fun refreshTracks() {
        if (refreshPending) {
            refreshAgain = true
            return
        }
        val generation = fileGeneration
        refreshPending = true
        work.query(::readTracks) { info ->
            refreshPending = false
            if (generation == fileGeneration && !loading && !stopping) {
                applyTrackInfo(info)
                watchPicture()
                invalidateState()
            }
            if (refreshAgain) {
                refreshAgain = false
                refreshTracks()
            }
        }
    }

    private fun readTracks(): MpvTrackInfo {
        val groups=mutableListOf<Tracks.Group>()
        val width = native.getPropertyInt("video-params/w")
        val height = native.getPropertyInt("video-params/h")
        val frameRate = native.getPropertyDouble("container-fps")
        val gamma = native.getPropertyString("video-params/gamma")
        var videoProfile: String? = null
        for(i in 0 until (native.getPropertyInt("track-list/count")?:0).coerceIn(0,256)) {
            val path="track-list/$i/";val id=native.getPropertyInt(path+"id")?:continue
            val type=native.getPropertyString(path+"type")?:continue
            if(type !in setOf("video","audio","sub"))continue
            val selected = native.getPropertyBoolean(path + "selected") == true
            if (selected && type == "video") videoProfile = native.getPropertyString(path + "codec-profile")
            val codec=native.getPropertyString(path+"codec").orEmpty()
            val mime=when(codec){
                "aac"->MimeTypes.AUDIO_AAC;"ac3"->MimeTypes.AUDIO_AC3;"eac3"->MimeTypes.AUDIO_E_AC3;"dts","dca"->MimeTypes.AUDIO_DTS;"truehd"->MimeTypes.AUDIO_TRUEHD
                "h264"->MimeTypes.VIDEO_H264;"hevc"->MimeTypes.VIDEO_H265;"av1"->MimeTypes.VIDEO_AV1;"vp9"->MimeTypes.VIDEO_VP9
                "mpeg2video"->MimeTypes.VIDEO_MPEG2;"vp8"->MimeTypes.VIDEO_VP8;"vc1"->MimeTypes.VIDEO_VC1
                "vvc","h266"->"video/vvc";"ac4"->"audio/ac4";"mpegh_3d_audio"->"audio/mhm1";"iamf"->"audio/iamf"
                "ass","ssa"->MimeTypes.TEXT_SSA;"hdmv_pgs_subtitle"->MimeTypes.APPLICATION_PGS;"dvd_subtitle"->MimeTypes.APPLICATION_VOBSUB
                else->when(type){"audio"->"audio/"+codec;"sub"->MimeTypes.APPLICATION_SUBRIP;else->"video/"+codec}
            }
            val format=Format.Builder().setId("mpv:$type:$id").setSampleMimeType(mime).setLabel(native.getPropertyString(path+"title")?:codec)
                .setLanguage(native.getPropertyString(path+"lang")).setSelectionFlags(if(native.getPropertyBoolean(path+"forced")==true)C.SELECTION_FLAG_FORCED else 0)
                .apply {if(type=="video"){setWidth(width ?: -1);setHeight(height ?: -1);setFrameRate(frameRate?.toFloat() ?: -1f)
                    val transfer=when(gamma){"pq"->C.COLOR_TRANSFER_ST2084;"hlg"->C.COLOR_TRANSFER_HLG;else->null}
                    transfer?.let {setColorInfo(ColorInfo.Builder().setColorTransfer(it).build())}}
                    if(type=="audio") {setChannelCount(native.getPropertyInt(path+"demux-channel-count")?:-1);setSampleRate(native.getPropertyInt(path+"demux-samplerate")?:-1)} }.build()
            groups+=Tracks.Group(TrackGroup(format.id!!,format),false,intArrayOf(C.FORMAT_HANDLED),booleanArrayOf(selected))
        }
        return MpvTrackInfo(
            Tracks(groups), VideoSize(width ?: 0, height ?: 0), videoProfile,
            native.getPropertyString("video-params/pixelformat"),
            native.getPropertyString("audio-out-params/format"),
            native.getPropertyInt("sid"), native.getPropertyInt("secondary-sid"),
            native.getPropertyString("hwdec-current") == "no",
        )
    }

    private fun applyTrackInfo(info: MpvTrackInfo) {
        trackInfo = info
        tracks = info.tracks
        size = info.size
        selectedSecondaryId = info.secondarySubtitleId
        mpvSoftwareVideo = info.softwareVideo
        currentVideoMime = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.getTrackFormat(0)?.sampleMimeType
        applyVideoDecoder()
        applyAudioEffects()
    }

    private fun applyTracks(value:TrackSelectionParameters) {
        for(type in listOf(C.TRACK_TYPE_AUDIO,C.TRACK_TYPE_TEXT)) {
            val property=if(type==C.TRACK_TYPE_AUDIO)"aid" else "sid"
            if(type in value.disabledTrackTypes) {setString(property,"no");if(type==C.TRACK_TYPE_TEXT){setString("secondary-sid","no");secondaryLanguage=null;externalSubtitle=null;externalGlobal=false;subtitleDelay(subtitleOffset)};continue}
            val override=value.overrides.values.firstOrNull {it.type==type}
            if(type==C.TRACK_TYPE_TEXT&&override!=null){externalGlobal=false;externalSubtitle=null;subtitleDelay(subtitleOffset)}
            val chosen = override?.let {
                val format = it.trackIndices.firstOrNull()?.let(it.mediaTrackGroup::getFormat) ?: return@let null
                matchingPlaybackTrack(tracks, type, format)
            }
            chosen?.mediaTrackGroup?.id?.substringAfterLast(':')?.toIntOrNull()?.let { setInt(property, it) }
        }
    }
    private fun loaded() {
        if (fileLoadingInfoPending || stopping) return
        val generation = fileGeneration
        fileLoadingInfoPending = true
        work.query({
            val duration = native.getPropertyDouble("duration")
            val canSeek = native.getPropertyBoolean("seekable")
            val info = readTracks()
            MpvLoadedInfo(duration, canSeek, info, readChapters())
        }) { info ->
            if (generation != fileGeneration || stopping) return@query
            fileLoadingInfoPending = false
            nativeChapters = info.chapters
            finishLoading(info)
        }
    }

    private fun finishLoading(info: MpvLoadedInfo) {
        loading=false;busy=false;status=Player.STATE_READY
        info.duration?.takeIf {it>0}?.let {durations[partIndex]=(it*1000).toLong()}
        applyTrackInfo(info.tracks)
        applyTracks(parameters)
        secondaryLanguage?.let {lang -> tracks.groups.firstOrNull {it.type==C.TRACK_TYPE_TEXT && it.getTrackFormat(0).language==lang && it.mediaTrackGroup.id.substringAfterLast(':').toIntOrNull()!=trackInfo.primarySubtitleId}?.let {setInt("secondary-sid",it.mediaTrackGroup.id.substringAfterLast(':').toInt())} }
        val remaining=(pendingSeek-prefix(partIndex)).coerceAtLeast(0)
        val length=durations[partIndex]
        if(length!=null && remaining>=length && partIndex<source.urls.lastIndex){load(partIndex+1,pendingSeek);return}
        if(remaining>0 && info.seekable==false) {pendingSeek=prefix(partIndex);position=pendingSeek;waitingSeek=false
            toast("This source cannot resume. Starting from the beginning.")
        } else if(remaining>0)command(arrayOf("seek",(remaining/1000.0).toString(),"absolute+exact")) else waitingSeek=false
        additionalAudio?.let {command(arrayOf("audio-add",uri(it),"select"))}
        audioDelay(audioOffset)
        externalSubtitle?.let {command(arrayOf("sub-add",it.absolutePath,"select"))}
        subtitleDelay(subtitleOffset)
        setBoolean("pause",!wanted||focusPaused)
        watchPicture()
        invalidateState()
    }
    private fun eof() {
        if(loading||stopping)return
        if(partIndex<source.urls.lastIndex)load(partIndex+1,prefix(partIndex+1))
        else if(repeat!=Player.REPEAT_MODE_OFF)load(0,0)
        else {status=Player.STATE_ENDED;busy=false;invalidateState()}
    }
    private fun onMain(action:()->Unit){handler.post {if(!closed)try {action()}catch(_:Exception){fail()}}}
    private fun checkFileFailure() {
        val generation = fileGeneration
        work.query({
            if (native.getPropertyBoolean("idle-active") == true) native.getPropertyString("audio-codec-name") != null
            else null
        }) { hasAudio ->
            if (hasAudio != null && generation == fileGeneration && !stopping && status != Player.STATE_ENDED) {
                failedFile(hasAudio)
            }
        }
    }

    private fun failedFile(hasAudio: Boolean) {
        if (transport?.failureCode == null && voOverride == null && rendererSession.fallback()) {
            if (videoSurface != null) setString("vo", "gpu")
            android.widget.Toast.makeText(context,"Trying the stable video renderer",android.widget.Toast.LENGTH_SHORT).show()
            load(partIndex,position);return
        }
        if(!pcmAttempted && config.passthrough && transport?.failureCode==null && hasAudio) {
            pcmAttempted=true;setString("audio-spdif","")
            android.widget.Toast.makeText(context,"Trying decoded audio output",android.widget.Toast.LENGTH_SHORT).show()
            load(partIndex,position);return
        }
        fail()
    }
    private fun fail(code:Int?=null){handler.removeCallbacks(startupTick);resetPicture();refreshPending=false;refreshAgain=false;fileLoadingInfoPending=false;telemetry.finishQuery(null);status=Player.STATE_IDLE;busy=false;error=PlaybackException("Compatibility playback failed. Try another version or server quality.",null,code?:transport?.failureCode?:PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED);invalidateState()}
    override fun eventProperty(property:String)=onMain {
        // #717: no sound output (between files, or stopped) clears the kept channel count.
        if (property=="audio-out-params/channel-count") { cachedOutputChannels=0; return@onMain }
        if (!loading && !stopping) refreshTracks() }
    override fun eventProperty(property:String,value:Long) {
        if(property=="audio-out-params/channel-count")onMain {
            val changed=cachedOutputChannels!=value.toInt(); cachedOutputChannels=value.toInt()
            // #717: the filters depend on it (Dialogue boost on a stereo mix), so they follow a change.
            if(changed && !stopping)applyAudioEffects()
        }
    }
    override fun eventProperty(property:String,value:String)=eventProperty(property)
    override fun eventProperty(property: String, value: Double) {
        val receivedAt = SystemClock.elapsedRealtime()
        onMain {
            when (property) {
                "time-pos" -> if (!loading && !stopping && value.isFinite()) {
                    val at = (value * 1_000).toLong()
                    val offset = prefix(partIndex)
                    telemetry.receivedPosition(offset + at, receivedAt)
                    if (!waitingSeek || approximateSeek || kotlin.math.abs(at - (pendingSeek - offset)) < 2_000) {
                        waitingSeek = false
                        approximateSeek = false
                        partPosition = at
                        position = offset + partPosition
                    }
                }
                "duration" -> if (value > 0) durations[partIndex] = (value * 1_000).toLong()
                "demuxer-cache-time" -> buffered = prefix(partIndex) + (value * 1_000).toLong()
            }
            invalidateState()
        }
    }

    override fun eventProperty(property:String,value:Boolean)=onMain {
        when (property) {
            "pause" -> telemetry.paused = value
            "paused-for-cache" -> {
                busy = value
                if (!loading && status != Player.STATE_ENDED && status != Player.STATE_IDLE) {
                    status = if (value) Player.STATE_BUFFERING else Player.STATE_READY
                }
                watchPicture()
            }
            "eof-reached" -> if (value) eof()
            "seekable" -> seekable = value
        }
        invalidateState()
    }
    override fun event(eventId:Int)=onMain {
        when(eventId){MPVLib.MpvEvent.MPV_EVENT_START_FILE->fileEvents.started();MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED->loaded();MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG->if (!loading && !stopping) refreshTracks()}
    }
    /** libmpv 1.1.0 reports why a file ended; only an error retries. */
    override fun eventEndFile(reason:Int,error:Int)=onMain {
        if(!stopping)fileEvents.ended(reason)
    }
    // The parts of the state that never change, built once: the state is rebuilt on every position update.
    private fun commandsFor(canSeek:Boolean)=Player.Commands.Builder().addAll(
        Player.COMMAND_PLAY_PAUSE,Player.COMMAND_PREPARE,Player.COMMAND_STOP,Player.COMMAND_RELEASE,
        Player.COMMAND_SET_SPEED_AND_PITCH,Player.COMMAND_SET_REPEAT_MODE,Player.COMMAND_SET_VIDEO_SURFACE,
        Player.COMMAND_SET_VOLUME,Player.COMMAND_GET_VOLUME,Player.COMMAND_GET_AUDIO_ATTRIBUTES,
        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,Player.COMMAND_GET_TIMELINE,Player.COMMAND_GET_METADATA,
        Player.COMMAND_GET_TRACKS,Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,Player.COMMAND_GET_TEXT,
    ).apply {if(canSeek)addAll(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,Player.COMMAND_SEEK_BACK,Player.COMMAND_SEEK_FORWARD,Player.COMMAND_SEEK_TO_DEFAULT_POSITION)}.build()
    private val seekCommands by lazy {commandsFor(true)}
    private val fixedCommands by lazy {commandsFor(false)}
    private val stateMediaItem by lazy {MediaItem.Builder().setMediaId(source.key).setMediaMetadata(MediaMetadata.Builder().setTitle(source.title).build()).build()}
    private val stateAudioAttributes by lazy {AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()}
    override fun getState():State {
        val commands=if(seekable)seekCommands else fixedCommands
        val item=MediaItemData.Builder(source.key).setMediaItem(stateMediaItem)
            .setTracks(tracks).setIsSeekable(seekable).setIsDynamic(source.live).setDurationUs(total().let {if(it==C.TIME_UNSET)it else it*1000}).build()
        val firstFrame=rendered;rendered=false
        return State.Builder().setAvailableCommands(commands).setPlaylist(listOf(item)).setCurrentMediaItemIndex(0).setPlaybackState(status)
            .setPlayWhenReady(wanted,Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).setPlaybackSuppressionReason(if(focusPaused)Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS else Player.PLAYBACK_SUPPRESSION_REASON_NONE)
            .setIsLoading(busy).setContentPositionMs(position).setContentBufferedPositionMs {buffered.coerceAtLeast(position)}
            .setTotalBufferedDurationMs {(buffered-position).coerceAtLeast(0)}.setTrackSelectionParameters(parameters).setPlaybackParameters(playback)
            .setVideoSize(size).setSurfaceSize(surfaceSize).setAudioAttributes(stateAudioAttributes).setVolume(gain).setRepeatMode(repeat).setPlayerError(error).setNewlyRenderedFirstFrame(firstFrame).build()
    }
    private fun done():ListenableFuture<*> = Futures.immediateVoidFuture()
    override fun handlePrepare(): ListenableFuture<*> {
        if (status != Player.STATE_IDLE) return done()
        error = null
        stopping = false
        loading = true
        val at = position.coerceAtLeast(0)
        prepareSource(partAt(at), at)
        return done()
    }
    private fun partAt(target: Long): Int {
        var index = 0
        while (index < source.urls.lastIndex && durations[index] != null && target >= prefix(index) + durations[index]!!) index++
        return index
    }
    override fun handleSetPlayWhenReady(playWhenReady:Boolean):ListenableFuture<*> {wanted=playWhenReady;if(wanted)focusPaused=audioManager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        setBoolean("pause",!wanted||focusPaused);return done()}
    fun seekNavigation(positionMs: Long, fast: Boolean) {
        navigationSeek=fast
        try { seekTo(positionMs) } finally { navigationSeek=false }
    }
    override fun handleSeek(mediaItemIndex:Int,positionMs:Long,seekCommand:Int):ListenableFuture<*> {
        approximateSeek=navigationSeek
        val target=positionMs.coerceAtLeast(0);val index=partAt(target)
        // Not prepared (or stopped/failed): remember the position for the next prepare, load nothing.
        if (status == Player.STATE_IDLE && pendingLoad == null) {
            pendingSeek = target
            position = target
        } else if (pendingLoad != null) {
            pendingLoad = index to target
            position = target
        } else if(index!=partIndex)load(index,target) else if (loading) {
            pendingSeek = target
            position = target
        } else {pendingSeek=target;waitingSeek=true;command(arrayOf("seek",((target-prefix(index)).coerceAtLeast(0)/1000.0).toString(),SeekPreference.flags(if(navigationSeek) "fast" else "precise",false)));position=target;status=Player.STATE_READY;setBoolean("pause",!wanted||focusPaused)}
        return done()
    }
    override fun handleSetTrackSelectionParameters(trackSelectionParameters:TrackSelectionParameters):ListenableFuture<*> {parameters=trackSelectionParameters;applyTracks(parameters);refreshTracks();return done()}
    override fun handleSetPlaybackParameters(playbackParameters:PlaybackParameters):ListenableFuture<*> {playback=playbackParameters;setDouble("speed",playback.speed.toDouble());return done()}
    override fun handleSetRepeatMode(repeatMode:Int):ListenableFuture<*> {repeat=repeatMode;return done()}
    override fun handleSetVolume(volume:Float):ListenableFuture<*> {gain=volume;applyVolume();return done()}
    override fun handleStop():ListenableFuture<*> {pendingLoad=null;resetPicture();stopping=true;wanted=false;status=Player.STATE_IDLE;busy=false;command(arrayOf("stop"));return done()}
    override fun handleSetVideoOutput(videoOutput:Any):ListenableFuture<*> {
        if (output === videoOutput) return done()
        handleClearVideoOutput(null)
        output = videoOutput
        when (videoOutput) {
            is Surface -> show(videoOutput, 0, 0)
            is SurfaceView -> {
                val own = MpvSurfaceView(videoOutput)
                mpvSurfaceView = own
                attach(own.view.holder)
                own.attach()
            }
            is SurfaceHolder -> attach(videoOutput)
            is TextureView -> {
                texture = videoOutput
                previousTextureListener = videoOutput.surfaceTextureListener
                videoOutput.surfaceTextureListener = textureCallback
                if (videoOutput.isAvailable) videoOutput.surfaceTexture?.let {
                    textureCallback.onSurfaceTextureAvailable(it, videoOutput.width, videoOutput.height)
                }
            }
        }
        return done()
    }
    private fun attach(value:SurfaceHolder) {holder?.removeCallback(callback);holder=value;value.addCallback(callback)
        if(value.surface.isValid)show(value.surface,value.surfaceFrame.width(),value.surfaceFrame.height())}
    private var voOverride: String? = null
    @Volatile private var surfaceGeneration = 0L
    private var pictureGeneration = 0L
    private var pictureDeadline = 0L
    private var picturePending = false
    private var pictureFinished = false
    private var pictureConfirmed = false
    private val picturePoll = Runnable {
        val surface = videoSurface ?: return@Runnable
        val generation = pictureGeneration
        if (!canCheckPicture()) return@Runnable
        val expectedOutput = voOverride ?: renderer
        picturePending = true
        work.query({
            if (native.getPropertyString("current-vo") != expectedOutput || videoOff()) false
            else if (expectedOutput == "mediacodec_embed") (native.getPropertyInt("video-out-params/w") ?: 0) > 0
            else native.getPropertyBoolean("video-frame-info/interlaced") != null
        }) { frame ->
            if (generation != pictureGeneration) return@query
            if (!frame || mpvSurfaceView == null) {
                finishPictureCheck(generation, frame)
                return@query
            }
            // Android makes the actual readback on RenderThread. No frame or pixels leave this view.
            val sample = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(surface, Rect(0, 0, 1, 1), sample, { result ->
                    sample.recycle()
                    finishPictureCheck(generation, result == PixelCopy.SUCCESS)
                }, handler)
            } catch (_: IllegalArgumentException) {
                sample.recycle()
                finishPictureCheck(generation, false)
            }
        }
    }

    private fun show(surface: Surface, width: Int, height: Int) {
        if (!surface.isValid || videoSurface === surface) return
        if (videoSurface != null) hide()
        val generation = ++surfaceGeneration
        videoSurface = surface
        val outputRenderer = voOverride ?: renderer
        if (width > 0 && height > 0) surfaceSize = androidx.media3.common.util.Size(width, height)
        work.execute {
            if (generation != surfaceGeneration || !surface.isValid) return@execute
            native.attachSurface(surface)
            if (width > 0 && height > 0) native.setPropertyString("android-surface-size", "${width}x$height")
            // As mpv-android's BaseMPVView: render into this surface, then turn the output back on.
            native.setOptionString("force-window", "yes")
            native.setPropertyString("vo", outputRenderer)
            if (videoOff()) native.setPropertyString("vid", "auto")
        }
        pendingLoad?.let { (index, at) -> load(index, at) }
        watchPicture()
    }

    private fun videoOff(): Boolean {
        val vid = native.getPropertyString("vid")
        return vid == null || vid == "no" || vid == "false"
    }

    private fun canCheckPicture() =
        !closed && !stopping && !loading && !busy && status == Player.STATE_READY &&
            videoSurface?.isValid == true && currentVideoMime != null

    private fun resetPicture() {
        handler.removeCallbacks(picturePoll)
        pictureGeneration++
        picturePending = false
        pictureDeadline = 0
        pictureFinished = false
        pictureConfirmed = false
        rendered = false
    }

    private fun watchPicture() {
        if (!canCheckPicture()) {
            pictureDeadline = 0
            return
        }
        if (picturePending || pictureFinished || pictureDeadline != 0L) return
        pictureDeadline = SystemClock.uptimeMillis() + 4_000
        handler.removeCallbacks(picturePoll)
        handler.post(picturePoll)
    }

    private fun finishPictureCheck(generation: Long, frame: Boolean) {
        if (closed || generation != pictureGeneration) return
        picturePending = false
        if (!canCheckPicture()) {
            pictureDeadline = 0
            return
        }
        if (frame) {
            pictureFinished = true
            pictureConfirmed = true
            rendered = true
            invalidateState()
            return
        }
        if (pictureDeadline == 0L) pictureDeadline = SystemClock.uptimeMillis() + 4_000
        if (SystemClock.uptimeMillis() >= pictureDeadline) {
            if (!retryPicture()) {
                pictureFinished = true
                return
            }
            pictureDeadline = SystemClock.uptimeMillis() + 4_000
        }
        handler.postDelayed(picturePoll, 500)
    }

    private fun retryPicture(): Boolean {
        when {
            rendererSession.fallback() -> toast("Trying the stable video renderer")
            voOverride == null -> {
                voOverride = "mediacodec_embed"
                toast("Trying the TV's own video output")
            }
            else -> {
                toast("This player can't show the picture on this TV. Switch back to the standard engine.")
                return false
            }
        }
        val directOutput = voOverride
        val outputRenderer = directOutput ?: renderer
        work.execute {
            if (directOutput != null) native.setPropertyString("hwdec", "mediacodec")
            native.setPropertyString("vo", outputRenderer)
            native.setPropertyString("vid", "auto")
        }
        return true
    }
    private fun toast(text:String)=android.widget.Toast.makeText(context,text,android.widget.Toast.LENGTH_SHORT).show()
    /** Detaches mpv from the surface; [synchronous] when the surface is gone as soon as the caller returns. */
    private fun hide(synchronous: Boolean = false) {
        resetPicture()
        if (videoSurface == null) return
        videoSurface = null
        surfaceGeneration++
        val detach = {
            native.setPropertyString("vo", "null")
            native.setPropertyString("force-window", "no")
            native.detachSurface()
        }
        if (synchronous) work.executeAndWait(SURFACE_DETACH_TIMEOUT_MS, detach) else work.execute(detach)
    }

    private fun retireOwnedSurface() {
        val surface = ownedSurface ?: return
        ownedSurface = null
        retiredSurfaces += surface
        work.query({ surface.release() }) { retiredSurfaces.remove(surface) }
    }

    private fun clearViewCallbacks() {
        holder?.removeCallback(callback)
        holder = null
        mpvSurfaceView?.detach()
        mpvSurfaceView = null
        texture?.let { if (it.surfaceTextureListener === textureCallback) it.surfaceTextureListener = previousTextureListener }
        texture = null
        previousTextureListener = null
        output = null
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        if (videoOutput == null || videoOutput === output) {
            // Removing Ember's own SurfaceView destroys its surface, so mpv lets go of it first.
            hide(synchronous = mpvSurfaceView != null)
            clearViewCallbacks()
            retireOwnedSurface()
        }
        return done()
    }

    override fun handleRelease(): ListenableFuture<*> {
        if (closed) return done()
        hide(synchronous = mpvSurfaceView != null)
        closed = true
        surfaceGeneration++
        clearViewCallbacks()
        handler.removeCallbacksAndMessages(null)
        runCatching { context.unregisterReceiver(noisy) }
        audioManager.abandonAudioFocusRequest(focus)
        val surfaces = retiredSurfaces.toList() + listOfNotNull(ownedSurface)
        val files = temporary.toList()
        val opened = descriptors.toList()
        transport?.close()
        work.close {
            try {
                native.removeObserver(this)
                native.destroy()
            } finally {
                surfaces.forEach(Surface::release)
                opened.forEach { runCatching { it.close() } }
                files.forEach(File::delete)
            }
        }
        return done()
    }

    fun geometry(zoom:String,ratio:Float) {
        setDouble("video-zoom",0.0)
        setDouble("panscan",if(zoom=="crop")1.0 else 0.0)
        setBoolean("keepaspect",zoom!="stretch")
        setString("video-aspect-override",if(ratio>0)ratio.toString() else "no")
    }
    fun volumeBoost(db:Double){boostGain=Math.pow(10.0,db/20.0);applyVolume()}
    private fun applyVolume(){setDouble("volume",gain*100.0*boostGain*(if(ducked)DUCK_VOLUME else 1.0))}
    fun audioDelay(ms:Long){audioOffset=ms;setDouble("audio-delay",(ms-(if(wholeTitleAudio)prefix(partIndex) else 0L))/1000.0)}
    fun subtitleDelay(ms:Long){subtitleOffset=ms;setDouble("sub-delay",SubtitleTiming.nativeDelay(ms,subtitleRate,if(externalGlobal)prefix(partIndex) else 0L))}
    fun subtitleSpeed(value:Float){subtitleRate=SubtitleTiming.rate(value);setDouble("sub-speed",SubtitleTiming.nativeSpeed(value));subtitleDelay(subtitleOffset)}
    val secondaryId get()=selectedSecondaryId
    fun secondary(id:Int?) {
        if(id!=null && id==trackInfo.primarySubtitleId)return
        selectedSecondaryId = id
        secondaryLanguage=tracks.groups.firstOrNull {it.type==C.TRACK_TYPE_TEXT&&it.mediaTrackGroup.id.substringAfterLast(':').toIntOrNull()==id}?.getTrackFormat(0)?.language
        setString("secondary-sid",id?.toString()?:"no")
    }
    fun secondaryDelay(ms:Long){setDouble("secondary-sub-delay",ms/1000.0)}
    fun external(text:String,format:String,wholeFile:Boolean=false):Boolean {
        if(format !in setOf("srt","vtt","ass"))return false
        val file=File.createTempFile("player-sub-",".$format",context.cacheDir);file.writeText(text);temporary+=file
        parameters=parameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
        externalSubtitle=file;externalGlobal=wholeFile;subtitleDelay(subtitleOffset)
        command(arrayOf("sub-add",file.absolutePath,"select"));refreshTracks();invalidateState();return true
    }
    fun externalFile(file:File,companions:List<File> = emptyList()) {
        temporary+=file;temporary+=companions;externalSubtitle=file;externalGlobal=true;subtitleDelay(subtitleOffset)
        parameters=parameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
        command(arrayOf("sub-add",file.absolutePath,"select"));refreshTracks();invalidateState()
    }
    fun additionalAudio(uri:String){additionalAudio=uri;wholeTitleAudio=true;command(arrayOf("audio-add",uri(uri),"select"));audioDelay(audioOffset)}
    fun picture(deband:Boolean,interpolate:Boolean,scale:String,deinterlace:String = "off") {
        deinterlacing=deinterlace
        setBoolean("deband",deband)
        applyVideoDecoder()
        val mode=NativeDeinterlacing.mode(deinterlacing)
        work.execute { if (native.getPropertyString("deinterlace") != mode) native.setPropertyString("deinterlace", mode) }
        setString("video-sync",if(interpolate)"display-resample" else "audio")
        setBoolean("interpolation",interpolate);setString("scale",scale)
    }
    fun captionStyle(c:app.ember.tv.data.SubtitleConfig) {
        setString("sub-ass-override",if(c.authoredStyles&&!c.systemStyle)"no" else "force")
        setString("sub-color",if(c.color=="yellow")"#FFFFE650" else "#FFFFFFFF")
        setDouble("sub-font-size",when(c.size){"small"->30.0;"large"->48.0;"xlarge"->58.0;else->38.0})
        setDouble("sub-pos",when(c.position){"low"->100.0;"high"->80.0;else->95.0})
        setString("sub-border-style",if(c.background=="box")"background-box" else "outline-and-shadow")
        setString("sub-back-color",if(c.background=="box")"#BE000000" else "#00000000")
        setString("sub-border-color","#FF000000");setDouble("sub-border-size",if(c.background=="outline")2.5 else 0.0)
        setDouble("sub-shadow-offset",if(c.background=="shadow")2.5 else 0.0)
        setBoolean("sub-bold",false);setBoolean("sub-italic",false)
        // #219: the chosen font, as far as this player can find it; a custom one is looked up in Ember's font folder.
        runCatching {
            when(app.ember.tv.data.SubtitleFonts.normalize(c.font)) {
                app.ember.tv.data.SubtitleFonts.DEFAULT -> {}
                app.ember.tv.data.SubtitleFonts.CUSTOM -> if(app.ember.tv.data.SubtitleFonts.hasCustom(context)&&c.customFontName.isNotBlank()) {
                    setString("sub-fonts-dir",app.ember.tv.data.SubtitleFonts.file(context).parentFile!!.absolutePath)
                    setString("sub-font",c.customFontName)
                }
                else -> app.ember.tv.data.SubtitleFonts.systemFamily(c.font)?.let {setString("sub-font",it)}
            }
        }
        if(c.systemStyle) {
            val manager=context.getSystemService(Context.CAPTIONING_SERVICE) as? android.view.accessibility.CaptioningManager
            manager?.let {
                val style=it.userStyle
                fun color(value:Int)="#%08X".format(java.util.Locale.ROOT,value)
                setString("sub-color",color(style.foregroundColor))
                setString("sub-back-color",color(style.backgroundColor))
                setString("sub-border-style",if(android.graphics.Color.alpha(style.backgroundColor)>0)"background-box" else "outline-and-shadow")
                setString("sub-border-color",color(style.edgeColor))
                setDouble("sub-border-size",if(style.edgeType==android.view.accessibility.CaptioningManager.CaptionStyle.EDGE_TYPE_OUTLINE)2.5 else 0.0)
                setDouble("sub-shadow-offset",if(style.edgeType==android.view.accessibility.CaptioningManager.CaptionStyle.EDGE_TYPE_DROP_SHADOW)2.5 else 0.0)
                setDouble("sub-font-size",38.0*it.fontScale*when(c.size){"small"->0.8;"large"->1.25;"xlarge"->1.5;else->1.0})
                setBoolean("sub-bold",style.typeface?.isBold==true);setBoolean("sub-italic",style.typeface?.isItalic==true)
            }
        }
    }
    fun chapters(): List<app.ember.tv.mediaserver.Chapter> {
        val offset = prefix(partIndex)
        return nativeChapters.map { it.copy(startMs = it.startMs + offset) }
    }

    private fun readChapters(): List<app.ember.tv.mediaserver.Chapter> = (0 until (native.getPropertyInt("chapter-list/count")?:0).coerceAtMost(2000)).mapNotNull {i->
        val time=native.getPropertyDouble("chapter-list/$i/time")?:return@mapNotNull null
        app.ember.tv.mediaserver.Chapter(native.getPropertyString("chapter-list/$i/title")?:"Chapter ${i+1}",(time*1000).toLong())
    }
    val audioEffectsAvailable get() = AudioProcessingPolicy.allowed(
        tracks.groups.firstOrNull {it.type==C.TRACK_TYPE_AUDIO && it.isSelected}?.getTrackFormat(0)?.sampleMimeType,
        config.passthrough,isPassthrough(),pcmAttempted)
    fun audioEffects(value: AudioEffects): Boolean { requestedEffects=value;return applyAudioEffects() }
    private fun applyAudioEffects(): Boolean {
        val count=tracks.groups.firstOrNull {it.type==C.TRACK_TYPE_AUDIO && it.isSelected}?.getTrackFormat(0)?.channelCount ?: 2
        val value=if(audioEffectsAvailable)requestedEffects.nativeFilters(count,outputChannels) else ""
        if(value==appliedEffects)return true
        // Unsupported optional processing must not turn a playable title into an error.
        return runCatching { setString("af",value); appliedEffects=value;true }.getOrDefault(false)
    }
    fun isPassthrough() = trackInfo.audioFormat?.startsWith("spdif") == true
    /** Channels mpv sends to the device, 0 before sound starts; #717: kept from mpv's events, never read on the spot. */
    @Volatile private var cachedOutputChannels = 0
    val outputChannels get() = cachedOutputChannels
    private fun decoderChoice():NativeDecoderChoice {
        val preference=config.decoderRules.preference(source.urls[partIndex],currentVideoMime,source.filename)
        return NativeDecoderProfile.choose(requestedDecoderProfile, manualSoftwareVideo, preference, config.ffmpegVideo=="always", deinterlacing,
            NativeDecoderProfile.shield(Build.MANUFACTURER, Build.MODEL),
            NativeDecoderProfile.hi10p(currentVideoMime, trackInfo.profile, trackInfo.pixelFormat), allowHi10p)
    }
    private fun applyVideoDecoder() {
        val choice=decoderChoice()
        if (voOverride != null || choice == appliedDecoder) return
        choice.options.forEach {(key,value)->setString(key,value)}
        appliedDecoder=choice
    }
    fun decoderProfile(value:String,hi10p:Boolean=allowHi10p) {
        requestedDecoderProfile=NativeDecoderProfile.normalized(value);allowHi10p=hi10p
        manualSoftwareVideo=null;appliedDecoder=null;applyVideoDecoder()
    }
    val decoderProfileLabel get()=if(appliedDecoder?.hi10p==true)"Automatic · Hi10P software fallback" else NativeDecoderProfile.choices.first {it.first==NativeDecoderProfile.normalized(requestedDecoderProfile)}.second
    fun softwareVideo(enabled:Boolean){manualSoftwareVideo=enabled;applyVideoDecoder()}
    val softwareVideo get() = mpvSoftwareVideo || appliedDecoder?.hardware == "no"
    /** An explicit choice from Settings or the player's options; it clears an earlier automatic fallback. */
    fun renderer(value:String) {
        rendererSession.select(RendererPolicy.initial(value))
        if (voOverride != null) {
            voOverride = null
            appliedDecoder = null
            applyVideoDecoder()
        }
        if (videoSurface != null) setString("vo", renderer)
        resetPicture()
        watchPicture()
    }
    val rendererLabel get()=RendererPolicy.label(renderer)+if(rendererSession.recovered)" · after a failure" else ""
    /** #415: read live numbers on the mpv thread and return the most recent sample to the UI. */
    fun liveStats(): MpvLiveStats {
        if (!closed && telemetry.beginQuery()) {
            val outputRenderer = voOverride ?: renderer
            val recovered = rendererSession.recovered
            val deinterlaceMode = deinterlacing
            val generation = fileGeneration
            work.query({
                val activeRenderer = native.getPropertyString("current-vo")
                val output = (activeRenderer ?: outputRenderer) +
                    if (recovered) " (stable fallback)" else ""
                val stats = MpvLiveStats(
                    dropped = listOfNotNull(native.getPropertyInt("frame-drop-count"), native.getPropertyInt("decoder-frame-drop-count")).sum(),
                    aheadSeconds = native.getPropertyDouble("demuxer-cache-duration"),
                    speedBps = native.getPropertyInt("cache-speed")?.toLong()?.times(8),
                    hwdec = native.getPropertyString("hwdec-current"),
                    renderer = output,
                    audioOut = native.getPropertyString("audio-out-params/format"),
                    activeRenderer = activeRenderer,
                )
                val data = mapOf(
                    "Engine" to "Compatibility (libmpv)",
                    "Video decoder" to stats.hwdec.orEmpty(),
                    "Renderer requested" to outputRenderer,
                    "Renderer active" to (activeRenderer ?: "Unreported"),
                    "Decoded video transfer" to native.getPropertyString("video-params/gamma").orEmpty(),
                    "Deinterlacing mode" to deinterlaceMode,
                    "Renderer input transfer" to native.getPropertyString("video-out-params/gamma").orEmpty(),
                    "Audio output" to stats.audioOut.orEmpty(),
                    "Audio driver" to native.getPropertyString("current-ao").orEmpty(),
                )
                Triple(stats, data, SystemClock.elapsedRealtime())
            }) { (stats, data, sampledAt) ->
                val currentFile = generation == fileGeneration
                telemetry.finishQuery(sampledAt.takeIf { currentFile })
                if (currentFile) {
                    liveInfo = stats
                    diagnosticsData = data
                    mpvSoftwareVideo = stats.hwdec == "no"
                }
            }
        }
        return liveInfo ?: MpvLiveStats(0, null, null, null, renderer, trackInfo.audioFormat)
    }

    fun diagnosticStatus(): MpvDiagnosticStatus = telemetry.snapshot()

    fun diagnosticFrame(): String = when {
        videoSurface?.isValid != true -> "No surface"
        pictureConfirmed -> if (mpvSurfaceView != null) "First frame received" else "Frame decoded"
        pictureFinished -> "No frame confirmed"
        else -> "Waiting for frame"
    }

    fun diagnostics(): Map<String, String> {
        val status = diagnosticStatus()
        val state = when {
            stopping -> "Stopped"
            focusPaused -> "Waiting for audio focus"
            !wanted -> "Paused"
            loading || busy -> "Buffering"
            status.paused == true -> "Paused by mpv"
            this.status == Player.STATE_ENDED -> "Ended"
            this.status == Player.STATE_IDLE -> "Idle"
            else -> "Playing requested"
        }
        return diagnosticsData.ifEmpty {
            mapOf("Engine" to "Compatibility (libmpv)", "Renderer requested" to (voOverride ?: renderer))
        } + mapOf(
            "mpv position" to status.positionLabel(),
            "Player timeline" to PlaybackErrors.clock(currentPosition),
            "Output query" to status.queryLabel(),
            "Output sample age" to (status.sampleAgeMs?.let { "${it / 1_000} s" } ?: "No sample"),
            "Video output" to diagnosticFrame(),
            "Playback state" to state,
            "mpv pause" to (status.paused?.toString() ?: "Unknown"),
        )
    }

    private fun setString(key: String, value: String) = work.execute { native.setPropertyString(key, value) }
    private fun setDouble(key: String, value: Double) = work.execute { native.setPropertyDouble(key, value) }
    private fun setBoolean(key: String, value: Boolean) = work.execute { native.setPropertyBoolean(key, value) }
    private fun setInt(key: String, value: Int) = work.execute { native.setPropertyInt(key, value) }
    private fun command(args: Array<String>) = work.execute { native.command(args) }
}

private data class MpvTrackInfo(
    val tracks: Tracks = Tracks.EMPTY,
    val size: VideoSize = VideoSize.UNKNOWN,
    val profile: String? = null,
    val pixelFormat: String? = null,
    val audioFormat: String? = null,
    val primarySubtitleId: Int? = null,
    val secondarySubtitleId: Int? = null,
    val softwareVideo: Boolean = false,
)

private data class MpvLoadedInfo(
    val duration: Double?,
    val seekable: Boolean?,
    val tracks: MpvTrackInfo,
    val chapters: List<app.ember.tv.mediaserver.Chapter>,
)

internal data class MpvLiveStats(
    val dropped: Int,
    val aheadSeconds: Double?,
    val speedBps: Long?,
    val hwdec: String?,
    val renderer: String,
    val audioOut: String?,
    val activeRenderer: String? = null,
)

/** How long a destroyed surface may wait for mpv to let go of it. */
private const val SURFACE_DETACH_TIMEOUT_MS = 2_000L
/** Volume while another app holds focus with ducking (about -14 dB). */
private const val DUCK_VOLUME = 0.2
