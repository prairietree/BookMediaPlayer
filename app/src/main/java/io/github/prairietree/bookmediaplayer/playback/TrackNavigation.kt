package io.github.prairietree.bookmediaplayer.playback

internal fun previousTrackIndex(currentIndex: Int, positionMs: Long): Int =
    if (positionMs <= 3_000 && currentIndex > 0) currentIndex - 1 else currentIndex
