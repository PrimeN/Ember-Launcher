package app.ember.tv.player.nuvio

/** Nuvio Arc: one direct (passthrough) AudioTrack open or probe at a time; HALs fail on overlapping opens. */
internal object DirectOpenProbeLock
