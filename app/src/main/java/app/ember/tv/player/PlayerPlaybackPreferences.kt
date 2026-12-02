package app.ember.tv.player

import androidx.media3.common.util.UnstableApi

@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.navigateSeek(target: Long) {
    playbackEngine?.navigate(target,SeekPreference.fast(config.seekMode))
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.changeAudioEffects(value: AudioEffects) {
    config=config.copy(audioEffects=value)
    saveConfig()
    audioEffectState.value=value
    if(playbackEngine?.compatibility?.audioEffects(value)==false)
        android.widget.Toast.makeText(this,"Audio effects are unavailable for this output",android.widget.Toast.LENGTH_SHORT).show()
    changed()
}

/**
 * #533: saves the player's settings for every video, except what the player's settings menu changed
 * for this video only (engine and stats HUD), which keep their saved values.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.saveConfig() {
    val keep = videoOnly
    prefs.playbackConfig = config.copy(engine = keep.engine ?: config.engine, hud = keep.hud ?: config.hud)
}

/** The saved values the settings menu changed for this video only; null where it changed nothing. */
internal class VideoOnly(var engine: String? = null, var hud: String? = null)

/** [row] from the player's settings menu, changing this video only: the saved value stays for the others. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.forThisVideo(row: OptionRow): OptionRow = OptionRow(
    row.title, row.value, row.choices, row.selected, row.icon, row.note,
    onPick = { i ->
        val saved = prefs.playbackConfig
        val keep = VideoOnly(videoOnly.engine ?: saved.engine, videoOnly.hud ?: saved.hud)
        row.onPick(i)
        videoOnly.engine = keep.engine; videoOnly.hud = keep.hud
        saveConfig()
    },
    action = row.action, toggle = row.toggle,
)

/** #540: the next video starts with the saved engine, stats HUD and normal speed again. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.endVideoOnly() {
    videoOnly.engine?.let { saved -> if (saved != config.engine) { config = config.copy(engine = saved); playbackEngine?.mode(saved) } }
    videoOnly.hud?.let { saved -> if (saved != config.hud) { config = config.copy(hud = saved); handler.removeCallbacks(statsTicker); handler.post(statsTicker) } }
    videoOnly.engine = null; videoOnly.hud = null
    if (speed != 1f) { speed = 1f; player?.setPlaybackSpeed(1f) }
}
