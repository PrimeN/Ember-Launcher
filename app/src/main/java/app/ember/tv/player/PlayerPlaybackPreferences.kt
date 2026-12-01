package app.ember.tv.player

import androidx.media3.common.util.UnstableApi

@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.navigateSeek(target: Long) {
    playbackEngine?.navigate(target,SeekPreference.fast(config.seekMode))
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerActivity.changeAudioEffects(value: AudioEffects) {
    config=config.copy(audioEffects=value)
    prefs.playbackConfig=config
    audioEffectState.value=value
    if(playbackEngine?.compatibility?.audioEffects(value)==false)
        android.widget.Toast.makeText(this,"Audio effects are unavailable for this output",android.widget.Toast.LENGTH_SHORT).show()
    changed()
}

