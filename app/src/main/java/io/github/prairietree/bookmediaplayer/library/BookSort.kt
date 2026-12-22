package io.github.prairietree.bookmediaplayer.library

import java.util.Locale

enum class BookSort {
    LAST_PLAYED,
    LAST_ADDED,
    TITLE,
}

internal fun sortBooks(books: List<Book>, sort: BookSort): List<Book> = when (sort) {
    BookSort.LAST_PLAYED -> books.sortedWith(
        compareByDescending<Book> { it.lastPlayedAt }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id },
    )
    BookSort.LAST_ADDED -> books.sortedWith(
        compareByDescending<Book> { it.createdAt }.thenByDescending { it.id },
    )
    BookSort.TITLE -> books.sortedWith(
        compareBy(String.CASE_INSENSITIVE_ORDER) { book: Book -> book.displayTitle() }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id },
    )
}

private val AudioExtensions = setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav")

internal fun displayTitle(raw: String): String {
    val extension = raw.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val withoutExtension = if (extension in AudioExtensions) raw.substringBeforeLast('.') else raw
    return withoutExtension.replace('_', ' ').trim()
}

internal fun Book.displayTitle(): String = customTitle ?: displayTitle(title)

internal fun matchesLibrarySearch(
    book: Book,
    tagsByBookId: Map<Long, List<String>>,
    query: String,
): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    if (book.displayTitle().contains(trimmed, ignoreCase = true)) return true
    return tagsByBookId[book.id].orEmpty().any { it.contains(trimmed, ignoreCase = true) }
}
