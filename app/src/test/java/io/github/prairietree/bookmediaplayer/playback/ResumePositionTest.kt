package io.github.prairietree.bookmediaplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumePositionTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    @Test
    fun usesStrictTimeThresholds() {
        assertEquals(20_000, resumePosition(20_000, 0, 3 * hour))
        assertEquals(15_000, resumePosition(20_000, 0, 3 * hour + 1))
        assertEquals(15_000, resumePosition(20_000, 0, 3 * day))
        assertEquals(5_000, resumePosition(20_000, 0, 3 * day + 1))
    }

    @Test
    fun handlesMissingFutureAndNearStartPositions() {
        assertEquals(20_000, resumePosition(20_000, null, 4 * day))
        assertEquals(20_000, resumePosition(20_000, 4 * day, 0))
        assertEquals(0, resumePosition(3_000, 0, 4 * day))
    }
}
