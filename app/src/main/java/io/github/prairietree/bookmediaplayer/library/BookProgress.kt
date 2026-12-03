package io.github.prairietree.bookmediaplayer.library

internal fun Book.elapsedBookTimeMs(): Long? {
    val duration = durationMs?.takeIf { it > 0 } ?: return null
    val previousTracks = elapsedBeforeCurrentTrackMs.coerceIn(0, duration)
    return previousTracks + positionMs.coerceIn(0, duration - previousTracks)
}
