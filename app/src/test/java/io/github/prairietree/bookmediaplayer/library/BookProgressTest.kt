package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookProgressTest {
    @Test
    fun progressIncludesEarlierTracks() {
        val book = Book(
            sourceUri = "content://book",
            title = "Book",
            createdAt = 0,
            durationMs = 100_000,
            elapsedBeforeCurrentTrackMs = 40_000,
            positionMs = 10_000,
        )
        assertEquals(50_000L, book.elapsedBookTimeMs())
        assertEquals(10_000L, book.copy(elapsedBeforeCurrentTrackMs = 0).elapsedBookTimeMs())
    }

    @Test
    fun unavailableOrInvalidDurationHasNoProgress() {
        val book = Book(sourceUri = "content://book", title = "Book", createdAt = 0)
        assertNull(book.elapsedBookTimeMs())
        assertNull(book.copy(durationMs = 0).elapsedBookTimeMs())
    }

    @Test
    fun progressIsClampedToBookDurationWithoutOverflow() {
        val book = Book(
            sourceUri = "content://book",
            title = "Book",
            createdAt = 0,
            durationMs = 100_000,
            elapsedBeforeCurrentTrackMs = 90_000,
            positionMs = Long.MAX_VALUE,
        )
        assertEquals(100_000L, book.elapsedBookTimeMs())
        assertEquals(0L, book.copy(elapsedBeforeCurrentTrackMs = -1, positionMs = -1).elapsedBookTimeMs())
    }
}
