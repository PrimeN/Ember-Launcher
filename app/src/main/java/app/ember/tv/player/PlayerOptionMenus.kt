package app.ember.tv.player

import app.ember.tv.iptv.*
import app.ember.tv.R
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.launch
import java.util.Locale

// PlayerActivity's quick and options menus: rows, labels and the picture/sound settings they change.
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.openMenu(which: String, tab: String?) {
    updateSubtitleSheet()
    controls.audioTracks = audioTracks()
    controls.menuTab = tab ?: "playback"
    controls.menuRow = null
    controls.menuFocus = ""
    controls.menu = which
    controls.visible = false
    controls.optionsTick++
}

/** Addon sources: chapters from the MKV file itself, when the media server gave none (for the menu and for chapter skips). */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.loadFileChapters(p: ExoPlayer) {
    playbackEngine?.compatibility?.chapters()?.takeIf {it.isNotEmpty()}?.let {chapters=it;return}
    if (trailer || live || chapters.isNotEmpty() || !advanced && config.skipIntro == "off") return
    val url = currentUrl ?: return
    val mkv = p.videoFormat?.containerMimeType == MimeTypes.VIDEO_MATROSKA ||
        p.audioFormat?.containerMimeType == MimeTypes.VIDEO_MATROSKA ||
        url.substringBefore('?').endsWith(".mkv", ignoreCase = true)
    // Document IDs need not contain a filename, and an extractor may omit its container MIME.
    val local = android.net.Uri.parse(url).scheme in setOf(null, "content", "file")
    val mp4 = p.videoFormat?.containerMimeType == MimeTypes.VIDEO_MP4 || p.audioFormat?.containerMimeType == MimeTypes.AUDIO_MP4 ||
        listOf(".mp4", ".m4v", ".mov").any { url.substringBefore('?').endsWith(it, true) }
    if (!mkv && !mp4 && !local) return
    val forUrl = url
    val headers = sourceHeaders.toMap()
    metadataLoads.load({ MkvChapters.read(applicationContext, forUrl, headers) }) { found ->
        if (found.size > 1 && currentUrl == forUrl && chapters.isEmpty()) {
            chapters = found
            changed()
        }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.closeMenu() {
    controls.closeMenuSession()
    showControls()
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.changed() {
    if(itemInitialized)refreshControlsTitle()
    controls.optionsTick++
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.passthrough(): Boolean {
    playbackEngine?.compatibility?.let {return it.isPassthrough()}
    // #412: what Android opened, not a guess from the format.
    val output = standardAudioTrack ?: return false
    return !output.offload && !androidx.media3.common.util.Util.isEncodingLinearPcm(output.encoding)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.speedLabel(x: Float) = if (x == 1f) getString(R.string.pl_normal) else String.format(Locale.US, "%.2f", x).trimEnd('0').trimEnd('.') + "×"

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.boostLabel(i: Int) = if (i == 0) getString(R.string.ui_off) else "+${boosts[i] / 100} dB"

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.delayLabel(ms: Int) = when {
    ms == 0 -> getString(R.string.pl_delay_zero)
    ms > 0 -> getString(R.string.pl_delay_later, ms)
    else -> getString(R.string.pl_delay_earlier, ms)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.clock(ms: Long) = PlaybackErrors.clock(ms)

/** The rows of a menu: "quick", "video", "audio" or "subtitles". */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.optionRows(which: String): List<OptionRow> {
    val rows = allOptionRows(which)
    if (!live) return rows
    // #546: live TV can't change speed or seek, and a whole-title soundtrack or subtitle file doesn't fit a channel.
    val skip = setOf(getString(R.string.pl_playback_speed), "Seeking", "Load audio file", "Load subtitle file", "Subtitle speed", getString(R.string.pl_get_more))
    return rows.filterNot { it.title in skip }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
private fun PlayerActivity.allOptionRows(which: String): List<OptionRow> {
    val p = player ?: return emptyList()
    val tracks = controls.audioTracks.ifEmpty { audioTracks() }
    val audioIdx = tracks.indexOfFirst { it.second }
    val audioRow = OptionRow(
        getString(R.string.pl_sound_track), tracks.getOrNull(audioIdx)?.first ?: getString(R.string.ui_none), tracks.map { it.first }, audioIdx, MenuIcons.audio,
        onPick = { i ->
            pickAudioTrack(i)
            handler.postDelayed({ controls.audioTracks = audioTracks(); changed() }, 400)
        },
    )
    val subOpts = controls.subtitleOptions
    val subIdx = subOpts.indexOfFirst { it.second }
    val subRow = OptionRow(
        getString(R.string.settings_subtitles), subOpts.getOrNull(subIdx)?.first ?: getString(R.string.ui_off), subOpts.map { it.first }, subIdx, MenuIcons.subtitles,
        onPick = { i ->
            subtitleActions.getOrNull(i)?.let { subsTouched = true; it() }
            updateSubtitleSheet()
        },
    )
    val pass = passthrough()
    val boostRow = OptionRow(
        getString(R.string.pl_volume_boost), boostLabel(boostLevel), boosts.indices.map { boostLabel(it) }, boostLevel, MenuIcons.boost,
        note = if (pass) getString(R.string.pl_no_effect_while_the_sound_goes) else null,
        onPick = { setBoost(it) },
    )
    val speedRow = OptionRow(
        getString(R.string.pl_playback_speed), speedLabel(speed), speeds.map { speedLabel(it) }, speeds.indexOf(speed), MenuIcons.speed,
        note = if (pass) getString(R.string.pl_with_passthrough_the_sound_may_not) else null,
        onPick = { i -> speed = speeds[i]; p.setPlaybackSpeed(speed) },
    )
    return when (which) {
        // The player's settings button: the engine, speed and stats here; everything else on the full page.
        "quick" -> buildList {
            val video = optionRows("video")
            // #533: these change this video only; Settings sets them for every video.
            video.firstOrNull { it.title == "Playback engine" }?.let { add(forThisVideo(it)) }
            add(speedRow)
            video.firstOrNull { it.title == getString(R.string.pl_playback_stats_hud) }?.let { add(forThisVideo(it)) }
            add(OptionRow("Full settings", icon = MenuIcons.more, action = { openMenu("options", "playback") }))
        }
        "video" -> buildList {
            val engines=listOf("auto","standard","compatibility")
            add(OptionRow("Playback engine",if(playbackEngine?.compatibility!=null)"Compatibility" else "Standard",listOf("Automatic","Standard","Compatibility"),engines.indexOf(config.engine),onPick={i -> config=config.copy(engine=engines[i]);videoOnly.engine=null;saveConfig();playbackEngine?.mode(engines[i])}))
            playbackEngine?.compatibility?.let { native ->
                fun picture(){native.picture(config.deband,config.interpolation,config.scaler,config.deinterlacing)}
                val deinterlaceModes=listOf("off","auto","always")
                add(OptionRow("Deinterlacing",listOf("Off","Automatic","Always")[deinterlaceModes.indexOf(config.deinterlacing).coerceAtLeast(0)],listOf("Off","Automatic","Always"),deinterlaceModes.indexOf(config.deinterlacing).coerceAtLeast(0),
                    note="Automatic handles interlaced video. Always is for streams detected incorrectly. Uses more processing; leave Off for progressive video.",
                    onPick={config=config.copy(deinterlacing=deinterlaceModes[it]);saveConfig();picture()}))
                // On/off settings are switches that flip on OK (#105).
                add(OptionRow("Debanding",toggle=config.deband,action={config=config.copy(deband=!config.deband);saveConfig();picture()}))
                add(OptionRow("Frame smoothing",toggle=config.interpolation,note="Uses more graphics processing. Turn off if playback slows.",action={config=config.copy(interpolation=!config.interpolation);saveConfig();picture()}))
                val scales=listOf("bilinear","bicubic","lanczos")
                add(OptionRow("Upscaling",config.scaler,scales,scales.indexOf(config.scaler).coerceAtLeast(0),onPick={config=config.copy(scaler=scales[it]);saveConfig();picture()}))
            }
            val z = zooms.indexOfFirst { it.first == config.zoom }.coerceAtLeast(0)
            add(OptionRow(getString(R.string.pl_zoom), zooms[z].second, zooms.map { it.second }, z, onPick = { i -> config = config.copy(zoom = zooms[i].first); saveConfig(); applyZoom() }))
            add(OptionRow(getString(R.string.pl_aspect_ratio), aspects[aspect].first, aspects.map { it.first }, aspect, onPick = { i -> aspect = i; applyAspect() }))
            val ff = playbackEngine?.compatibility?.softwareVideo ?: codecs.ffmpegVideo
            add(
                OptionRow(
                    getString(R.string.pl_video_decoder), if (ff) getString(R.string.pl_ffmpeg_software) else getString(R.string.pl_tv_s_decoder), listOf(getString(R.string.pl_tv_s_decoder), getString(R.string.pl_ffmpeg_software)), if (ff) 1 else 0,
                    note = getString(R.string.pl_ffmpeg_plays_formats_the_tv_s),
                    onPick = { i -> if ((i == 1) != (playbackEngine?.compatibility?.softwareVideo ?: codecs.ffmpegVideo)) switchVideoDecoder(i == 1) },
                ),
            )
            // #311: decoding choices while Compatibility playback is active.
            playbackEngine?.compatibility?.let { native ->
                add(OptionRow("Compatibility decoding",native.decoderProfileLabel,NativeDecoderProfile.choices.map {it.second},
                    NativeDecoderProfile.choices.indexOfFirst {it.first==NativeDecoderProfile.normalized(config.compatibilityDecoder)},
                    note="Lighter software decoding skips some deblocking to reduce processor work.",
                    onPick={index->config=config.copy(compatibilityDecoder=NativeDecoderProfile.choices[index].first);saveConfig();native.decoderProfile(config.compatibilityDecoder,config.hi10pFallback);changed()}))
                add(OptionRow("Compatibility renderer",native.rendererLabel,RendererPolicy.choices.map {it.second},
                    RendererPolicy.choices.indexOfFirst {it.first==RendererPolicy.initial(config.compatibilityRenderer)},
                    note="Advanced gives better scaling and HDR tone mapping; if it fails, Ember retries once on Stable.",
                    onPick={index->config=config.copy(compatibilityRenderer=RendererPolicy.choices[index].first);saveConfig();native.renderer(config.compatibilityRenderer);changed()}))
                add(OptionRow("Save mpv diagnostics", note = "Store this playback snapshot in the device’s Crash log.", action = {
                    val at = System.currentTimeMillis()
                    val details = native.diagnostics().entries.joinToString("\n") { (label, value) -> "$label · $value" }
                    app.ember.tv.data.CrashLog.later {
                        val result = app.ember.tv.data.CrashLog.entryNow(at, "Compatibility playback diagnostics", details)
                        runOnUiThread {
                            if (!isFinishing) Toast.makeText(this@allOptionRows,
                                if (result.isSuccess) "Saved to Crash log" else "Could not save diagnostics", Toast.LENGTH_SHORT).show()
                        }
                    }
                }))
            }
            val h = huds.indexOfFirst { it.first == config.hud }.coerceAtLeast(0)
            add(
                OptionRow(getString(R.string.pl_playback_stats_hud), huds[h].second, huds.map { it.second }, h, onPick = { i ->
                    config = config.copy(hud = huds[i].first)
                    videoOnly.hud = null
                    saveConfig()
                    handler.removeCallbacks(statsTicker)
                    handler.post(statsTicker)
                }),
            )
        }
        "playback" -> buildList {
            if (chapters.isNotEmpty()) {
                val pos = p.currentPosition
                val cur = chapters.indexOfLast { it.startMs <= pos }.coerceAtLeast(0)
                add(OptionRow(getString(R.string.pl_chapters), clock(chapters[cur].startMs), chapters.map { clock(it.startMs) + "   " + it.name }, cur, onPick = { i -> p.seekTo(chapters[i].startMs) }))
            }
            add(speedRow)
            // #611: Seekr's pictures come from another copy of the title; this lines them up with yours.
            if (controls.seekrTrack != null) {
                val offsets = SeekrPictures.OFFSETS
                val label = { s: Int -> if (s == 0) "In step" else (if (s > 0) "+" else "") + "$s s" }
                add(OptionRow("Seekr picture timing", label(controls.seekrOffsetSec), offsets.map(label), offsets.indexOf(controls.seekrOffsetSec).coerceAtLeast(0),
                    note = "If seek pictures run ahead of or behind the video, move them until they match.",
                    onPick = { i -> controls.seekrOffsetSec = offsets[i]; changed() }))
            }
            add(OptionRow("Seeking",if(SeekPreference.fast(config.seekMode))"Fast / nearby keyframe" else "Precise",listOf("Precise","Fast / nearby keyframe"),if(SeekPreference.fast(config.seekMode))1 else 0,
                note="Resume positions and chapter/intro jumps stay precise.",onPick={config=config.copy(seekMode=if(it==1)"fast" else "precise");saveConfig()}))
            if(!live) {
                if(!trailer)add(OptionRow("Bookmarks",action={showBookmarks()}))
                val modes=listOf("off","one","all");val mode=fileQueue?.repeat ?: if(p.repeatMode==Player.REPEAT_MODE_ONE)"one" else "off"
                val labels=if(fileQueue!=null)listOf("Off","Repeat item","Repeat queue") else listOf("Off","Repeat item")
                add(OptionRow("Repeat",labels.getOrElse(modes.indexOf(mode)){"Off"},labels,modes.indexOf(mode).coerceAtLeast(0),onPick={i->if(fileQueue!=null)fileQueue!!.repeat=modes[i] else p.repeatMode=if(i==1)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF}))
                add(OptionRow("Set repeat start",repeatRange.start?.let { clock(it) }.orEmpty(),action={repeatRange.markStart(p.currentPosition);changed()}))
                if(repeatRange.start!=null)add(OptionRow("Set repeat end",repeatRange.end?.let { clock(it) }.orEmpty(),action={if(!repeatRange.markEnd(p.currentPosition))Toast.makeText(this@allOptionRows,"Choose an end at least one second after the start.",Toast.LENGTH_SHORT).show();subtitleTicker.refresh();changed()}))
                if(repeatRange.start!=null)add(OptionRow("Clear repeat range",action={repeatRange.clear();subtitleTicker.refresh();changed()}))
                fileQueue?.let {q->
                    add(OptionRow("Queue","${q.index+1} of ${q.items.size}",action={showFileQueue()}))
                    add(OptionRow("Add files to queue",action={pickFile("queue")}))
                }
            }
        }
        "audio" -> buildList {
            add(audioRow)
            add(OptionRow("Load audio file", "Whole-title soundtrack · compatibility playback", action={pickFile("audio")}))
            add(boostRow)
            val effectNote=if(pass || playbackEngine?.compatibility?.audioEffectsAvailable==false) "Passthrough is unchanged. Use decoded output to apply effects to this track." else "Decoded audio only; boosts reserve headroom to reduce clipping."
            add(OptionRow("Equalizer",AudioEffects.presets.firstOrNull {it.first==config.audioEffects.preset}?.second ?: "Off / flat",AudioEffects.presets.map {it.second},AudioEffects.presets.indexOfFirst {it.first==config.audioEffects.preset},note=effectNote,
                onPick={changeAudioEffects(config.audioEffects.copy(preset=AudioEffects.presets[it].first))}))
            val bassLevels=listOf(0,2,4,6)
            add(OptionRow("Bass",if(config.audioEffects.bass==0)"Off" else "+${config.audioEffects.bass} dB",bassLevels.map {if(it==0)"Off" else "+$it dB"},bassLevels.indexOf(config.audioEffects.bass),note=effectNote,
                onPick={changeAudioEffects(config.audioEffects.copy(bass=bassLevels[it]))}))
            add(OptionRow("Night listening",NightListening.choices.firstOrNull {it.first==config.audioEffects.compression}?.second ?: "Off",NightListening.choices.map {it.second},NightListening.choices.indexOfFirst {it.first==config.audioEffects.compression}.coerceAtLeast(0),
                note="Quieter loud scenes, clearer dialogue. Decoded sound only; passthrough is unchanged.",onPick={index->changeAudioEffects(config.audioEffects.copy(compression=NightListening.choices[index].first))}))
            val dialogueLevels=(0..AudioEffects.DIALOGUE_MAX_DB).toList()
            add(OptionRow("Dialogue boost",if(config.audioEffects.dialogueDb==0)"Off" else "+${config.audioEffects.dialogueDb} dB",dialogueLevels.map {if(it==0)"Off" else "+$it dB"},config.audioEffects.dialogueDb,note=dialogueBoostNote(pass),
                onPick={changeAudioEffects(config.audioEffects.copy(dialogue=dialogueLevels[it]))}))
            add(OptionRow("Audio channels",AudioEffects.channelChoices.firstOrNull {it.first==config.audioEffects.channels}?.second.orEmpty(),AudioEffects.channelChoices.map {it.second},AudioEffects.channelChoices.indexOfFirst {it.first==config.audioEffects.channels},note=effectNote,
                onPick={changeAudioEffects(config.audioEffects.copy(channels=AudioEffects.channelChoices[it].first))}))
            val ms = (audioDelay.us / 1000).toInt()
            val di = delays.indices.minByOrNull { kotlin.math.abs(delays[it] - ms) } ?: 10
            add(
                OptionRow(getString(R.string.pl_delay), (if(bluetoothOutput)"Bluetooth · " else "") + delayLabel(ms), delays.map { delayLabel(it) }, di,
                    note = getString(R.string.pl_lip_sync_later_sound_fixes_a),
                    onPick = { i -> audioDelay.us = delays[i] * 1000L; playbackEngine?.compatibility?.audioDelay(delays[i].toLong()); updateSoundLabel() }),
            )
            if (ms != config.outputDelay(bluetoothOutput)) add(OptionRow(getString(R.string.pl_keep_delay), action = { keepSound(); changed() }))
        }
        "subtitles" -> buildList {
            add(subRow)
            // #580
            // #586
            if (subsInitialized && subs.syncReferences().isNotEmpty())
                add(OptionRow("Sync subtitles", "Line up with a ★ subtitle made for this file", action = { closeMenu(); syncSubtitles() }))
            if (subsInitialized) subs.nextLanguage()?.let { lang ->
                add(OptionRow("Wrong subtitles?", "Try another ${app.ember.tv.data.Subtitles.languageName(lang)} one", action = { nextSubtitle(); changed() }))
            }
            add(OptionRow("Load subtitle file", "SRT, VTT, ASS, TTML, SUP or IDX + SUB",action={pickFile("sub")}))
            playbackEngine?.compatibility?.let { native ->
                val options=p.currentTracks.groups.filter {it.type==C.TRACK_TYPE_TEXT&&!it.isSelected}
                val ids=listOf<Int?>(null)+options.map {it.mediaTrackGroup.id.substringAfterLast(':').toInt()}
                val labels=listOf("Off")+options.map { val f=it.getTrackFormat(0);listOfNotNull(f.language?.let(app.ember.tv.data.Subtitles::languageName),f.label).joinToString(" · ") }
                add(OptionRow("Secondary subtitles",labels.getOrElse(ids.indexOf(native.secondaryId)){"Off"},labels,ids.indexOf(native.secondaryId).coerceAtLeast(0),onPick={native.secondary(ids[it])}))
                add(OptionRow("Secondary timing","Adjust separately",subShifts.map {String.format(Locale.US,"%+.2f s",it/1000.0)},20,onPick={native.secondaryDelay(subShifts[it])}))
            } ?: add(OptionRow("Dual subtitles","Use compatibility playback",action={playbackEngine?.switch();changed()}))
            val subtitleSpeeds=listOf(0.95904f,0.96f,1f,1.001f,1.041667f,1.042709f)
            val subSpeed=if(subsInitialized)subs.engine.speed else 1f
            add(OptionRow("Subtitle speed",String.format(Locale.US,"%.3f×",subSpeed),subtitleSpeeds.map {String.format(Locale.US,"%.3f×",it)},subtitleSpeeds.indexOf(subSpeed).coerceAtLeast(0),onPick={val value=subtitleSpeeds[it];subs.engine.speed=value;p.subtitleSpeed=value;playbackEngine?.compatibility?.subtitleSpeed(value)}))
            val off = if (subsInitialized) subs.engine.offsetMs else 0L
            val si = subShifts.indices.minByOrNull { kotlin.math.abs(subShifts[it] - off) } ?: 20
            add(
                OptionRow(getString(R.string.pl_timing), String.format(Locale.US, "%+.2f s", off / 1000.0), subShifts.map { String.format(Locale.US, "%+.2f s", it / 1000.0) }, si,
                    note = getString(R.string.pl_for_downloaded_subtitles_positive_the_text),
                    onPick = { i -> if (subsInitialized) { subs.engine.offsetMs = subShifts[i]; p.subtitleDelayMilliseconds = subShifts[i]; playbackEngine?.compatibility?.subtitleDelay(subShifts[i]); refreshSubtitlePanel() } }),
            )
            val c = prefs.subtitleConfig
            fun look(title: String, opts: List<Pair<String, String>>, cur: String, set: (String) -> app.ember.tv.data.SubtitleConfig) {
                val i = opts.indexOfFirst { it.first == cur }.coerceAtLeast(0)
                add(OptionRow(title, opts[i].second, opts.map { it.second }, i, onPick = { j -> applySubLook(set(opts[j].first)) }))
            }
            look(getString(R.string.pl_size), subSizes, c.size) { c.copy(size = it) }
            look(getString(R.string.pl_position), subPositions, c.position) { c.copy(position = it) }
            look(getString(R.string.pl_style), subLooks, c.background) { c.copy(background = it) }
            add(OptionRow(getString(R.string.pl_get_more), action = { closeMenu(); showInfo() }))
        }
        else -> emptyList()
    }
}

/** #586: lines the subtitle showing up with a ★ one made for this exact file. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.syncSubtitles() {
    if (!subsInitialized) return
    Toast.makeText(this, "Syncing subtitles…", Toast.LENGTH_SHORT).show()
    lifecycleScope.launch {
        val r = subs.syncToReference()
        val p = player
        if (r == null || p == null) {
            Toast.makeText(this@syncSubtitles, "Couldn't line these subtitles up. Try another one, or set the timing by hand.", Toast.LENGTH_LONG).show()
            return@launch
        }
        subs.engine.speed = r.speed; p.subtitleSpeed = r.speed; playbackEngine?.compatibility?.subtitleSpeed(r.speed)
        subs.engine.offsetMs = r.offsetMs; p.subtitleDelayMilliseconds = r.offsetMs; playbackEngine?.compatibility?.subtitleDelay(r.offsetMs)
        refreshSubtitlePanel(); updateSubtitleSheet()
        val speed = if (r.speed == 1f) "" else String.format(Locale.US, " · speed %.3f×", r.speed)
        Toast.makeText(this@syncSubtitles, String.format(Locale.US, "Subtitles synced: %+.1f s", r.offsetMs / 1000.0) + speed, Toast.LENGTH_LONG).show()
    }
}

/** #580: the next-best subtitle in the language showing. */
internal fun PlayerActivity.nextSubtitle() {
    if (!subsInitialized) return
    subsTouched = true
    if (!subs.tryNext()) Toast.makeText(this, "No other subtitles in this language.", Toast.LENGTH_SHORT).show()
    updateSubtitleSheet()
}

/** Subtitle size, position and style, changed while watching; kept for every video. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.applySubLook(c: app.ember.tv.data.SubtitleConfig) {
    prefs.subtitleConfig = c
    baseSubCfg = baseSubCfg?.copy(size = c.size, position = c.position, background = c.background) ?: c
    view.subtitleView?.let { SubtitleEngine.style(it, c) }
    if (subsInitialized) subs.engine.style(c)
    playbackEngine?.compatibility?.captionStyle(c)
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.setBoost(i: Int) {
    boostLevel = i
    val p = player ?: return
    playbackEngine?.compatibility?.let {it.volumeBoost(boosts[i]/100.0);return}
    // Session 0 is the whole TV's output; never touch it.
    if (i > 0 && p.audioSessionId == C.AUDIO_SESSION_ID_UNSET) {
        boostLevel = 0
        Toast.makeText(this, getString(R.string.pl_volume_boost_is_not_available_until), Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        if (i == 0) {
            loudness?.enabled = false
            return
        }
        val le = loudness ?: android.media.audiofx.LoudnessEnhancer(p.audioSessionId).also { loudness = it }
        le.setTargetGain(boosts[i])
        le.enabled = true
    }.onFailure {
        boostLevel = 0
        Toast.makeText(this, getString(R.string.pl_volume_boost_is_not_available_on), Toast.LENGTH_SHORT).show()
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.applyZoom() {
    playbackEngine?.compatibility?.geometry(config.zoom,aspects[aspect].second)
    view.resizeMode = when (config.zoom) {
        "crop" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        "stretch" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}

/** Forces a picture shape; Auto goes back to the video's own. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.applyAspect() {
    playbackEngine?.compatibility?.geometry(config.zoom,aspects[aspect].second)
    val frame = view.findViewById<androidx.media3.ui.AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame) ?: return
    val r = aspects[aspect].second
    if (r > 0f) {
        frame.setAspectRatio(r)
    } else {
        val v = player?.videoSize ?: return
        if (v.width > 0 && v.height > 0) frame.setAspectRatio(v.width * v.pixelWidthHeightRatio / v.height)
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun PlayerActivity.switchVideoDecoder(ffmpeg: Boolean) {
    val mode=if(ffmpeg)DecoderMode.FFMPEG else DecoderMode.AUTO
    userVideoMode=mode
    codecs.manualVideo=true
    codecs.ffmpegVideo=ffmpeg
    if(playbackEngine?.compatibility!=null)playbackEngine?.compatibility?.softwareVideo(ffmpeg) else decoderManager.selectVideoDecoder(mode)
}

/** Whether Dialogue boost can act on the current sound, and if not, why (as in Nuvio Arc). */
internal fun PlayerActivity.dialogueBoostNote(pass: Boolean): String {
    val mpv=playbackEngine?.compatibility
    if(pass || mpv?.audioEffectsAvailable==false) return "Passthrough is unchanged. Use decoded output to raise speech on this track."
    val trackChannels=player?.currentTracks?.groups?.firstOrNull {it.type==C.TRACK_TYPE_AUDIO && it.isSelected}?.getTrackFormat(0)?.channelCount ?: 0
    if(trackChannels in 1..2) return "This track is stereo, so there is no separate speech channel to raise."
    if(mpv!=null) return if(mpv.outputChannels>2) "With compatibility playback this works when the sound is mixed to stereo, for example on TV speakers." else DIALOGUE_BOOST_HELP
    val pcm=audioEffectState.pcmChannels
    if(pcm in 1..2) return "The sound reaches the player already mixed to stereo, so the speech channel can't be raised."
    return DIALOGUE_BOOST_HELP
}

private const val DIALOGUE_BOOST_HELP = "Raises the centre channel, where most speech is. Decoded 5.1 and 7.1 sound only."
