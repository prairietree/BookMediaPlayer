package io.github.prairietree.bookmediaplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNavigationTest {
    @Test
    fun previousRestartsTrackUnlessNearStart() {
        assertEquals(2, previousTrackIndex(2, 3_001))
        assertEquals(1, previousTrackIndex(2, 3_000))
        assertEquals(0, previousTrackIndex(0, 0))
    }
}
