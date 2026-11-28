package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    @Test
    fun sortsUnpaddedAndLargeTrackNumbersNaturally() {
        val names = listOf("Track 10.mp3", "Track 2.mp3", "Track 1.mp3", "Track 999999999999999999999.mp3")
        assertEquals(
            listOf("Track 1.mp3", "Track 2.mp3", "Track 10.mp3", "Track 999999999999999999999.mp3"),
            names.sortedWith(naturalFilenameOrder),
        )
    }
}
