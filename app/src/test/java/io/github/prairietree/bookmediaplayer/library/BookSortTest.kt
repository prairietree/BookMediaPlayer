package io.github.prairietree.bookmediaplayer.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSortTest {
    private val books = listOf(
        Book(id = 1, sourceUri = "one", title = "zebra.mp3", createdAt = 3, lastPlayedAt = 10),
        Book(id = 2, sourceUri = "two", title = "alpha_book.M4B", createdAt = 1, lastPlayedAt = 20),
        Book(id = 3, sourceUri = "three", title = "Beta", createdAt = 2),
        Book(id = 4, sourceUri = "four", title = "Alpha Book", createdAt = 4),
    )

    @Test
    fun lastPlayedPlacesUnplayedBooksLastAndUsesNewestAddedForTies() {
        assertEquals(listOf(2L, 1L, 4L, 3L), sortBooks(books, BookSort.LAST_PLAYED).map { it.id })
    }

    @Test
    fun lastAddedIgnoresPlayback() {
        assertEquals(listOf(4L, 1L, 3L, 2L), sortBooks(books, BookSort.LAST_ADDED).map { it.id })
    }

    @Test
    fun titleUsesDisplayedTitleCaseInsensitively() {
        assertEquals(listOf(4L, 2L, 3L, 1L), sortBooks(books, BookSort.TITLE).map { it.id })
    }

    @Test
    fun customTitlesAreDisplayedVerbatimAndDetermineTitleOrder() {
        val renamed = books[0].copy(customTitle = "AAA_book.mp3")
        assertEquals("AAA_book.mp3", renamed.displayTitle())
        assertEquals(1L, sortBooks(books.drop(1) + renamed, BookSort.TITLE).first().id)
    }

    @Test
    fun emptyOrWhitespaceSearchMatchesEveryBook() {
        val tags = mapOf(1L to listOf("favorite"))
        books.forEach { book ->
            assertTrue(matchesLibrarySearch(book, tags, ""))
            assertTrue(matchesLibrarySearch(book, emptyMap(), "   "))
        }
    }

    @Test
    fun searchMatchesDisplayedTitleCaseInsensitively() {
        val alpha = books[1]
        assertTrue(matchesLibrarySearch(alpha, emptyMap(), "ALP"))
        assertFalse(matchesLibrarySearch(alpha, emptyMap(), "sci"))
    }

    @Test
    fun searchMatchesPartialTagLabelCaseInsensitively() {
        val alpha = books[1]
        val tags = mapOf(2L to listOf("Sci-Fi Classics"))
        assertTrue(matchesLibrarySearch(alpha, tags, "sci-fi"))
        assertFalse(matchesLibrarySearch(alpha, emptyMap(), "classy"))
    }

    @Test
    fun searchExcludesBookWithNoMatchingTitleOrTag() {
        val beta = books[2]
        assertFalse(matchesLibrarySearch(beta, emptyMap(), "gamma"))
    }

    @Test
    fun bookWithoutTagsStillSupportsTitleSearch() {
        val zebra = books[0]
        assertTrue(matchesLibrarySearch(zebra, emptyMap(), "ebra"))
    }
}
