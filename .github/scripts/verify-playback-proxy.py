"""Fail the release build if R8 changes a method name used by PlaybackEngine."""

import re
import sys
from pathlib import Path


METHODS = {
    "androidx.media3.common.Player": set("""
        addListener removeListener prepare release stop getCurrentPosition getContentPosition
        seekBack seekForward seekTo seekToDefaultPosition seekToNextMediaItem seekToPreviousMediaItem
        seekToNext seekToPrevious setMediaItem setMediaItems replaceMediaItem replaceMediaItems
        removeMediaItem removeMediaItems clearMediaItems setTrackSelectionParameters
        setVideoSurface setVideoSurfaceView setVideoSurfaceHolder setVideoTextureView
        clearVideoSurface clearVideoSurfaceView clearVideoSurfaceHolder clearVideoTextureView
    """.split()),
    "androidx.media3.exoplayer.ExoPlayer": {"getVideoFormat", "getAudioFormat", "setMediaSource", "setMediaSources"},
    "androidx.media3.common.Player$Listener": {"onEvents"},
}


def verify(mapping):
    remaining = {owner: methods.copy() for owner, methods in METHODS.items()}
    # R8 can leave unchanged interface methods out of the mapping. The APK still
    # contains ExoPlayer.setMediaSources; check its name if R8 emits a mapping.
    remaining["androidx.media3.exoplayer.ExoPlayer"].discard("setMediaSources")
    renamed = set()
    owner = ""
    for line in mapping:
        if line.startswith("#") or not line.strip():
            continue
        if not line[0].isspace():
            owner = line.partition(" -> ")[0]
            continue
        if owner not in METHODS:
            continue
        method = re.fullmatch(r"(?:\d+:\d+:)?\S+ (\w+)\([^)]*\)(?::[\d:]+)? -> (\S+)", line.strip())
        if not method:
            continue
        original, actual = method.groups()
        if original in METHODS[owner]:
            remaining[owner].discard(original)
            if original != actual:
                renamed.add(f"{owner}.{original} -> {actual}")
    return sorted(renamed) + [
        f"{owner}.{method} missing from mapping"
        for owner, missing in remaining.items()
        for method in sorted(missing)
    ]


if __name__ == "__main__":
    with Path(sys.argv[1]).open(encoding="utf-8") as mapping:
        errors = verify(mapping)
    if errors:
        sys.exit("Release playback proxy method check failed:\n" + "\n".join(errors))
    print("Release playback proxy method names are intact.")
