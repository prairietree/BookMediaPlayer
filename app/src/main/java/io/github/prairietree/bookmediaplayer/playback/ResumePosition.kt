package io.github.prairietree.bookmediaplayer.playback

internal fun resumePosition(positionMs: Long, lastPlayedAt: Long?, now: Long): Long {
    val elapsed = if (lastPlayedAt == null || now < lastPlayedAt) 0 else now - lastPlayedAt
    val rewind = when {
        elapsed > 3L * 24 * 60 * 60 * 1000 -> 15_000L
        elapsed > 3L * 60 * 60 * 1000 -> 5_000L
        else -> 0L
    }
    return (positionMs - rewind).coerceAtLeast(0)
}
