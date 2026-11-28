package io.github.prairietree.bookmediaplayer.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.IOException
import java.util.Locale

internal data class FolderContents(val title: String, val tracks: List<BookTrack>)

internal class EmptyFolderException : IOException("Folder contains no supported audio files")

internal fun documentTitle(resolver: ContentResolver, uri: Uri): String =
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) throw IOException("Selected document has no metadata")
        val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (column < 0) null else cursor.getString(column)
    }?.takeIf { it.isNotBlank() } ?: throw IOException("Selected document has no display name")

internal fun scanFolder(resolver: ContentResolver, treeUri: Uri): FolderContents {
    val treeId = DocumentsContract.getTreeDocumentId(treeUri)
    val directory = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
    val title = documentTitle(resolver, directory)
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    val tracks: List<BookTrack> = resolver.query(children, projection, null, null, null)?.use { cursor ->
        val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
        buildList<BookTrack> {
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameColumn) ?: throw IOException("Folder contains an unnamed document")
                val mime = cursor.getString(mimeColumn)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR || !isAudioName(name)) continue
                val id = cursor.getString(idColumn) ?: throw IOException("Folder contains a document without an ID")
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                add(BookTrack(bookId = 0, trackIndex = 0, uri = uri.toString(), title = name, durationMs = probeDurationMs(resolver, uri)))
            }
        }
    } ?: throw IOException("Could not list folder contents")
    if (tracks.isEmpty()) throw EmptyFolderException()
    return FolderContents(
        title,
        tracks.sortedWith { a, b -> naturalFilenameOrder.compare(a.title, b.title) }
            .mapIndexed { index, track -> track.copy(trackIndex = index) },
    )
}

private fun isAudioName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase(Locale.ROOT) in
        setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav")
