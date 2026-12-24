package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackDisplayTest {
    @Test
    fun trackLocationDecodesSaFDocumentIdAndStripsVolumePrefix() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3AAudiobooks" +
            "/document/primary%3AAudiobooks%2FDune%2F01%20Intro.mp3"
        assertEquals(TrackLocation("01 Intro.mp3", "Audiobooks/Dune"), trackLocation(uri, "fallback"))
    }

    @Test
    fun trackLocationHandlesFileUrisWithoutDocumentSegment() {
        val location = trackLocation("file:///data/user/0/x/cache/a.wav", "fallback")
        assertEquals(TrackLocation("a.wav", "data/user/0/x/cache"), location)
    }

    @Test
    fun trackLocationFallsBackToFileTitleWhenPathHasNoFileName() {
        val location = trackLocation("content://host/tree/primary%3ADocs/document/", "My Book")
        assertEquals(TrackLocation("My Book", ""), location)
    }

    @Test
    fun trackLocationSurvivesMalformedPercentEncoding() {
        // "%zz" is invalid percent-encoding; decoding fails and the raw string is used as-is.
        val location = trackLocation("content://host/tree/x/document/primary%3Azz%2Fbad%20%zz.mp3", "fallback")
        assertEquals(TrackLocation("primary%3Azz%2Fbad%20%zz.mp3", ""), location)
    }

    @Test
    fun tracksForDisplaySynthesizesSingleRowForFileBooks() {
        val book = Book(id = 7, sourceUri = "file:///data/a.m4b", title = "Raw Title", createdAt = 1, customTitle = "My Book")
        val result = tracksForDisplay(book, emptyList())
        assertEquals(1, result.size)
        assertEquals(BookTrack(7, 0, "file:///data/a.m4b", "My Book", null), result[0])
    }

    @Test
    fun tracksForDisplayReturnsStoredTracksForFolderBooks() {
        val book = Book(id = 1, sourceUri = "content://tree", title = "Folder", createdAt = 1, sourceType = "FOLDER")
        val tracks = listOf(BookTrack(1, 0, "u0", "First"), BookTrack(1, 1, "u1", "Second"))
        assertEquals(tracks, tracksForDisplay(book, tracks))
    }
}
