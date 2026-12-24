package io.github.prairietree.bookmediaplayer.library

import java.net.URLDecoder

internal const val TRACK_PREVIEW_LIMIT = 7

/**
 * Returns the tracks to display for a book. Single-file books have no `book_tracks` rows, so one
 * row is synthesized from the book itself; multi-track books use the stored track list as-is.
 */
internal fun tracksForDisplay(book: Book, tracks: List<BookTrack>): List<BookTrack> =
    if (book.sourceType == "FILE") {
        listOf(BookTrack(book.id, 0, book.sourceUri, book.displayTitle(), book.durationMs))
    } else {
        tracks
    }

internal data class TrackLocation(val fileName: String, val folderPath: String)

private val VolumePrefixRegex = Regex("^[^/:]+:")

/**
 * Derives a display file name and folder path from a track URI without touching Android APIs so it
 * can run in JVM unit tests. Never throws: malformed percent-encoding falls back to the raw string.
 */
internal fun trackLocation(uri: String, fallbackName: String): TrackLocation {
    val isDocumentId = uri.contains("/document/")
    val raw = if (isDocumentId) uri.substringAfterLast("/document/") else uri.substringAfter("://", uri)
    val decoded = try {
        URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
    } catch (_: IllegalArgumentException) {
        raw
    }
    // For /document/ URIs the remainder is a document id, so strip a leading volume prefix like "primary:".
    val path = if (isDocumentId && VolumePrefixRegex.containsMatchIn(decoded)) {
        VolumePrefixRegex.replace(decoded, "")
    } else {
        decoded.trimStart('/')
    }
    val fileName = path.substringAfterLast('/').ifBlank { fallbackName }
    val folderPath = path.substringBeforeLast('/', "")
    return TrackLocation(fileName, folderPath)
}
